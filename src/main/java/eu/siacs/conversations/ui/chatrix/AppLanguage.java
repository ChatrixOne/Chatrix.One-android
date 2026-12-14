package eu.siacs.conversations.ui.chatrix;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.XmlResourceParser;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.core.widget.TextViewCompat;
import com.google.android.material.color.MaterialColors;
import androidx.preference.PreferenceManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.Config;
import eu.siacs.conversations.R;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.xmlpull.v1.XmlPullParser;

/**
 * Chatrix.One: in-app language choice from every translation the app ships.
 *
 * <p>Android 13 and newer keep a language per app and apply it everywhere. On Android 12 and
 * older, AppCompat applies it to the screens only, and reads its own stored copy only when the
 * first screen opens. So we keep our own copy ({@link #PREF_COPY}) and apply it to the app and the
 * background service at start ({@link #wrap(Context)}): notifications, channel names and toasts
 * then use the chosen language too.
 */
public final class AppLanguage {

    /** Follow the language of the phone or tablet. */
    public static final String DEVICE = "";

    /** Our copy of the choice, read only on Android 12 and older; {@link #DEVICE} or a tag. */
    static final String PREF_COPY = "chatrix_language_copy";

    private AppLanguage() {}

    /** Language tags listed in res/xml/locales_config.xml. */
    public static List<String> available(final Context context) {
        final List<String> tags = new ArrayList<>();
        try (final XmlResourceParser parser = context.getResources().getXml(R.xml.locales_config)) {
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "locale".equals(parser.getName())) {
                    final String name =
                            parser.getAttributeValue(
                                    "http://schemas.android.com/apk/res/android", "name");
                    if (name != null && !name.isEmpty()) {
                        tags.add(name);
                    }
                }
                event = parser.next();
            }
        } catch (final Exception e) {
            Log.d(Config.LOGTAG, "could not read locales_config", e);
        }
        return tags;
    }

    /** The available tag chosen in the app, or {@link #DEVICE}. */
    public static String chosen(final Context context) {
        final LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        final Locale current = locales.isEmpty() ? null : locales.get(0);
        if (current == null) {
            return DEVICE;
        }
        final List<String> tags = available(context);
        for (final String tag : tags) {
            if (Locale.forLanguageTag(tag).equals(current)) {
                return tag;
            }
        }
        for (final String tag : tags) {
            if (Locale.forLanguageTag(tag).getLanguage().equals(current.getLanguage())) {
                return tag;
            }
        }
        return DEVICE;
    }

    public static void set(final Context context, final String tag) {
        remember(PreferenceManager.getDefaultSharedPreferences(context), Build.VERSION.SDK_INT, tag);
        if (tag.equals(chosen(context))) {
            return;
        }
        AppCompatDelegate.setApplicationLocales(
                tag.isEmpty()
                        ? LocaleListCompat.getEmptyLocaleList()
                        : LocaleListCompat.forLanguageTags(tag));
    }

    /** Android 13 (API 33) and newer apply the per-app language to the whole app themselves. */
    static boolean androidKeepsIt(final int sdk) {
        return sdk >= Build.VERSION_CODES.TIRAMISU;
    }

    /** Stores our copy of a choice made in the app (Android 12 and older only). */
    static void remember(final SharedPreferences prefs, final int sdk, final String tag) {
        if (!androidKeepsIt(sdk)) {
            prefs.edit().putString(PREF_COPY, tag).apply();
        }
    }

    /**
     * The app's or the service's base context with the language chosen in the app, on Android 12
     * and older; otherwise {@code base} itself. Hook in attachBaseContext of the Application and
     * of XmppConnectionService. A change applies there from the next app start.
     */
    public static Context wrap(final Context base) {
        if (androidKeepsIt(Build.VERSION.SDK_INT)) {
            return base;
        }
        try {
            return wrap(base, Build.VERSION.SDK_INT, available(base));
        } catch (final RuntimeException e) {
            if (BuildConfig.DEBUG) {
                throw e;
            }
            Log.w(Config.LOGTAG, "could not apply the app language", e);
            return base;
        }
    }

    static Context wrap(final Context base, final int sdk, final List<String> available) {
        if (androidKeepsIt(sdk)) {
            return base;
        }
        // read without a type: a wrong type (restored or edited preferences) means no choice
        final Object stored = PreferenceManager.getDefaultSharedPreferences(base).getAll().get(PREF_COPY);
        final Locale locale = stored instanceof String tag ? usable(tag, available) : null;
        return locale == null ? base : base.createConfigurationContext(override(locale));
    }

    /**
     * Only the language: the other settings stay unset, so dark mode, font size and rotation keep
     * following the phone (Android applies an override on top of every later change).
     */
    static Configuration override(final Locale locale) {
        final Configuration config = new Configuration();
        config.fontScale = 0f; // unset; Android 6 starts it at 1, which would pin the font size
        config.setLocale(locale);
        return config;
    }

    /** The locale for a stored tag, or null for the device language and for unknown values. */
    @Nullable
    static Locale usable(@Nullable final String tag, final List<String> available) {
        if (tag == null || tag.isEmpty() || !available.contains(tag)) {
            return null;
        }
        return Locale.forLanguageTag(tag);
    }

    /**
     * For a language picked before our copy existed: once the first screen has opened, AppCompat
     * has read its stored choice (on Android 12 and older it does so while attaching the screen),
     * and we copy it. Hook in the Application's onCreate.
     */
    public static void copyOnFirstScreen(final Application app) {
        if (androidKeepsIt(Build.VERSION.SDK_INT)) {
            return;
        }
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        if (!prefs.contains(PREF_COPY)) {
            app.registerActivityLifecycleCallbacks(new FirstScreen(app, prefs));
        }
    }

    /** Copies a chosen language once; never overwrites a copy, never stores "no choice". */
    static void copyOnce(final SharedPreferences prefs, final String chosen) {
        if (!chosen.isEmpty() && !prefs.contains(PREF_COPY)) {
            prefs.edit().putString(PREF_COPY, chosen).apply();
        }
    }

    private static final class FirstScreen implements Application.ActivityLifecycleCallbacks {

        private final Application app;
        private final SharedPreferences prefs;

        private FirstScreen(final Application app, final SharedPreferences prefs) {
            this.app = app;
            this.prefs = prefs;
        }

        @Override
        public void onActivityCreated(
                @NonNull final Activity activity, @Nullable final Bundle savedInstanceState) {
            // other screens do not load AppCompat's stored choice
            if (activity instanceof AppCompatActivity) {
                app.unregisterActivityLifecycleCallbacks(this);
                copyOnce(prefs, chosen(activity));
            }
        }

        @Override
        public void onActivityStarted(@NonNull final Activity activity) {}

        @Override
        public void onActivityResumed(@NonNull final Activity activity) {}

        @Override
        public void onActivityPaused(@NonNull final Activity activity) {}

        @Override
        public void onActivityStopped(@NonNull final Activity activity) {}

        @Override
        public void onActivitySaveInstanceState(
                @NonNull final Activity activity, @NonNull final Bundle outState) {}

        @Override
        public void onActivityDestroyed(@NonNull final Activity activity) {}
    }

    /** Values for a list: {@link #DEVICE} first, then all languages sorted by their own name. */
    public static List<String> values(final Context context) {
        final List<String> tags = available(context);
        final Map<String, String> names = names(tags);
        final Collator collator = Collator.getInstance();
        tags.sort(Comparator.comparing(names::get, collator));
        tags.add(0, DEVICE);
        return tags;
    }

    /** Names for {@link #values(Context)}, each language written in that language. */
    public static CharSequence[] entries(final Context context, final List<String> values) {
        final Map<String, String> names = names(available(context));
        final CharSequence[] entries = new CharSequence[values.size()];
        for (int i = 0; i < values.size(); ++i) {
            final String tag = values.get(i);
            entries[i] =
                    tag.isEmpty()
                            ? context.getString(R.string.chatrix_language_device)
                            : names.get(tag);
        }
        return entries;
    }

    /** Label for a button: the chosen language, or "Device language". */
    public static String label(final Context context) {
        final String tag = chosen(context);
        return tag.isEmpty()
                ? context.getString(R.string.chatrix_language_device)
                : names(available(context)).get(tag);
    }

    /**
     * Shows the language list in a Material dialog and applies the choice. Below the title, a
     * short note says which translations were made automatically.
     */
    public static void showPicker(final Context context) {
        final List<String> values = values(context);
        final int checked = Math.max(0, values.indexOf(chosen(context)));
        new MaterialAlertDialogBuilder(context)
                .setCustomTitle(title(context))
                .setSingleChoiceItems(
                        entries(context, values),
                        checked,
                        (dialog, which) -> {
                            dialog.dismiss();
                            set(context, values.get(which));
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Dialog title "Language" with the machine translation note under it. */
    private static View title(final Context context) {
        final int pad = Math.round(24 * context.getResources().getDisplayMetrics().density);
        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, pad / 2);
        final TextView title = new TextView(context);
        TextViewCompat.setTextAppearance(
                title, com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall);
        title.setTextColor(
                MaterialColors.getColor(
                        context, com.google.android.material.R.attr.colorOnSurface, Color.BLACK));
        title.setText(R.string.chatrix_pref_language);
        final TextView note = new TextView(context);
        TextViewCompat.setTextAppearance(
                note, com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        note.setTextColor(
                MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorOnSurfaceVariant,
                        Color.GRAY));
        note.setText(R.string.chatrix_language_note);
        note.setPadding(0, pad / 3, 0, 0);
        layout.addView(title);
        layout.addView(note);
        return layout;
    }

    private static Map<String, String> names(final List<String> tags) {
        final Map<String, Integer> perLanguage = new HashMap<>();
        for (final String tag : tags) {
            perLanguage.merge(Locale.forLanguageTag(tag).getLanguage(), 1, Integer::sum);
        }
        final Map<String, String> names = new HashMap<>();
        for (final String tag : tags) {
            final Locale locale = Locale.forLanguageTag(tag);
            // show the country only where two variants of one language exist (pt / pt-BR)
            final boolean ambiguous = perLanguage.getOrDefault(locale.getLanguage(), 0) > 1;
            String name =
                    ambiguous ? locale.getDisplayName(locale) : locale.getDisplayLanguage(locale);
            if (name == null || name.isEmpty() || name.equalsIgnoreCase(locale.getLanguage())) {
                name = tag;
            }
            names.put(tag, name.substring(0, 1).toUpperCase(locale) + name.substring(1));
        }
        return names;
    }
}
