package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import androidx.core.os.ConfigurationCompat;
import androidx.preference.PreferenceManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;

/**
 * Chatrix.One: on Android 12 and older the language chosen in the app also reaches the app and
 * the background service (notifications, channel names, toasts), not only the screens.
 */
@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppLanguageTest {

    private static final int ANDROID_12 = 32;
    private static final int ANDROID_13 = 33;
    private static final List<String> AVAILABLE = Arrays.asList("bg", "de", "pt", "pt-BR");

    private Context app;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit().clear().commit();
    }

    @Test
    public void oldAndroidGetsTheLanguageChosenInTheApp() {
        prefs.edit().putString(AppLanguage.PREF_COPY, "bg").commit();
        Assert.assertEquals("bg", language(AppLanguage.wrap(app, ANDROID_12, AVAILABLE)));
        prefs.edit().putString(AppLanguage.PREF_COPY, "pt-BR").commit();
        final Locale locale =
                ConfigurationCompat.getLocales(
                                AppLanguage.wrap(app, ANDROID_12, AVAILABLE)
                                        .getResources()
                                        .getConfiguration())
                        .get(0);
        Assert.assertEquals("pt", locale.getLanguage());
        Assert.assertEquals("BR", locale.getCountry());
    }

    @Test
    public void android13AndNewerApplyItThemselves() {
        prefs.edit().putString(AppLanguage.PREF_COPY, "bg").commit();
        Assert.assertSame(app, AppLanguage.wrap(app, ANDROID_13, AVAILABLE));
        Assert.assertSame(app, AppLanguage.wrap(app, 36, AVAILABLE));
    }

    @Test
    public void deviceLanguageWhenNothingIsChosen() {
        Assert.assertSame(app, AppLanguage.wrap(app, ANDROID_12, AVAILABLE));
        prefs.edit().putString(AppLanguage.PREF_COPY, AppLanguage.DEVICE).commit();
        Assert.assertSame(app, AppLanguage.wrap(app, ANDROID_12, AVAILABLE));
    }

    @Test
    public void unknownOrBrokenValuesFallBackToTheDeviceLanguage() {
        final StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 100_000; ++i) {
            huge.append('b');
        }
        for (final String value :
                new String[] {"xx", "BG", "bg ", "bg\u0000", "bg-", "../bg", "und", huge.toString()}) {
            prefs.edit().putString(AppLanguage.PREF_COPY, value).commit();
            Assert.assertSame(value, app, AppLanguage.wrap(app, ANDROID_12, AVAILABLE));
        }
        // a wrong type under our key (restored or edited preferences) must not stop the app
        prefs.edit().putInt(AppLanguage.PREF_COPY, 7).commit();
        Assert.assertSame(app, AppLanguage.wrap(app, ANDROID_12, AVAILABLE));
    }

    @Test
    public void onlyListedLanguagesAreUsed() {
        final Random random = new Random(20261214);
        final String letters = "abdegprtBRT-_ \u0000é";
        for (int i = 0; i < 20_000; ++i) {
            final StringBuilder tag = new StringBuilder();
            final int length = random.nextInt(7);
            for (int j = 0; j < length; ++j) {
                tag.append(letters.charAt(random.nextInt(letters.length())));
            }
            final Locale locale = AppLanguage.usable(tag.toString(), AVAILABLE);
            Assert.assertEquals(
                    tag.toString(), AVAILABLE.contains(tag.toString()), locale != null);
        }
        Assert.assertNull(AppLanguage.usable(null, AVAILABLE));
        Assert.assertNull(AppLanguage.usable("bg", List.of()));
    }

    @Test
    public void onlyTheLanguageIsOverridden() {
        final Configuration override = AppLanguage.override(Locale.forLanguageTag("bg"));
        Assert.assertEquals("bg", ConfigurationCompat.getLocales(override).get(0).getLanguage());
        // unset fields keep following the phone: dark mode, font size, rotation, screen
        Assert.assertEquals(0f, override.fontScale, 0f);
        Assert.assertEquals(Configuration.UI_MODE_TYPE_UNDEFINED, override.uiMode);
        Assert.assertEquals(Configuration.ORIENTATION_UNDEFINED, override.orientation);
        Assert.assertEquals(Configuration.SCREEN_WIDTH_DP_UNDEFINED, override.screenWidthDp);
        Assert.assertEquals(Configuration.DENSITY_DPI_UNDEFINED, override.densityDpi);
    }

    @Test
    public void choiceIsCopiedOnOldAndroidOnly() {
        AppLanguage.remember(prefs, ANDROID_13, "bg");
        Assert.assertFalse(prefs.contains(AppLanguage.PREF_COPY));
        AppLanguage.remember(prefs, ANDROID_12, "bg");
        Assert.assertEquals("bg", prefs.getString(AppLanguage.PREF_COPY, null));
        AppLanguage.remember(prefs, ANDROID_12, AppLanguage.DEVICE);
        Assert.assertEquals("", prefs.getString(AppLanguage.PREF_COPY, null));
    }

    @Test
    public void anEarlierChoiceIsCopiedOnceAndNeverOverwrites() {
        AppLanguage.copyOnce(prefs, AppLanguage.DEVICE);
        Assert.assertFalse("no choice is not stored", prefs.contains(AppLanguage.PREF_COPY));
        AppLanguage.copyOnce(prefs, "de");
        Assert.assertEquals("de", prefs.getString(AppLanguage.PREF_COPY, null));
        AppLanguage.copyOnce(prefs, "bg");
        Assert.assertEquals("de", prefs.getString(AppLanguage.PREF_COPY, null));
        prefs.edit().putString(AppLanguage.PREF_COPY, AppLanguage.DEVICE).commit();
        AppLanguage.copyOnce(prefs, "bg");
        Assert.assertEquals("device language chosen in the app stays", "", prefs.getString(AppLanguage.PREF_COPY, null));
    }

    @Test
    public void hooksAreInPlace() throws IOException {
        final String app = read("src/main/java/eu/siacs/conversations/Conversations.java");
        final String service =
                read("src/main/java/eu/siacs/conversations/services/XmppConnectionService.java");
        final String wrap =
                "super.attachBaseContext(eu.siacs.conversations.ui.chatrix.AppLanguage.wrap(base));";
        Assert.assertTrue("Application attachBaseContext", app.contains(wrap));
        Assert.assertTrue("service attachBaseContext", service.contains(wrap));
        Assert.assertTrue(
                "copy hook in Application.onCreate",
                app.contains("AppLanguage.copyOnFirstScreen(this);"));
        final String language =
                read("src/main/java/eu/siacs/conversations/ui/chatrix/AppLanguage.java");
        final String set = language.substring(language.indexOf("public static void set("));
        Assert.assertTrue(
                "set() stores the copy before anything else",
                set.indexOf("remember(") >= 0
                        && set.indexOf("remember(") < set.indexOf("chosen(context)")
                        && set.indexOf("remember(") < set.indexOf("setApplicationLocales"));
        Assert.assertTrue(language.contains("activity instanceof AppCompatActivity"));
    }

    private static String language(final Context context) {
        return ConfigurationCompat.getLocales(context.getResources().getConfiguration())
                .get(0)
                .getLanguage();
    }

    private static String read(final String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }
}
