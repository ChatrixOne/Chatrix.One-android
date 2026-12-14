package eu.siacs.conversations.ui.chatrix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: the start-up note about full-screen call notifications asks only on Android 14+,
 * only while the access is off and notifications are allowed, and once per install or update
 * (Android turns the access off again with every update of a sideloaded install).
 */
public class FullScreenCallNoteTest {

    private static final int ANDROID_13 = 33;
    private static final int ANDROID_14 = 34;
    private static final long UPDATED = 1_765_700_000_000L;
    private static final long NEVER = FullScreenCallNote.NEVER;

    private static boolean show(
            final int sdk, final boolean canUse, final boolean notify, final long shownFor) {
        return FullScreenCallNote.shouldShow(sdk, canUse, notify, UPDATED, shownFor);
    }

    @Test
    public void asksAfterAnUpdateWhenTheAccessIsOff() {
        Assert.assertTrue(show(ANDROID_14, false, true, NEVER));
        // asked for an older update
        Assert.assertTrue(show(ANDROID_14 + 2, false, true, UPDATED - 86_400_000L));
    }

    @Test
    public void asksOnlyOncePerInstallOrUpdate() {
        Assert.assertFalse(show(ANDROID_14, false, true, UPDATED));
    }

    @Test
    public void neverWhenTheAccessIsOn() {
        Assert.assertFalse(show(ANDROID_14, true, true, NEVER));
    }

    @Test
    public void notBeforeAndroid14() {
        // older Android has no such switch: the access is always there
        Assert.assertFalse(show(ANDROID_13, false, true, NEVER));
        Assert.assertFalse(show(23, false, true, NEVER));
    }

    @Test
    public void notWhileNotificationsAreOff() {
        // Android's own notification prompt comes first; the note on a later start
        Assert.assertFalse(show(ANDROID_14, false, false, NEVER));
    }

    @Test
    public void anUnknownUpdateTimeStillAsksOnce() {
        Assert.assertNotEquals(0L, NEVER);
        Assert.assertTrue(FullScreenCallNote.shouldShow(ANDROID_14, false, true, 0L, NEVER));
        Assert.assertFalse(FullScreenCallNote.shouldShow(ANDROID_14, false, true, 0L, 0L));
    }

    /** Source guard: the hook stays after the notification prompt, the texts stay upstream's. */
    @Test
    public void chatListAsksAfterTheNotificationPromptWithUpstreamTexts() throws IOException {
        final String activity =
                read("src/main/java/eu/siacs/conversations/ui/ConversationsActivity.java");
        final int start = activity.indexOf("private void showDialogsIfMainIsOverview()");
        Assert.assertTrue(start >= 0);
        final String body = activity.substring(start, activity.indexOf("\n    }\n", start));
        final int prompt = body.indexOf("requestNotificationPermissionIfNeeded();");
        final int note = body.indexOf("fullScreenCallNote.showIfNeeded(this, getPreferences());");
        Assert.assertTrue("hook missing", note >= 0);
        Assert.assertTrue(
                "note must come after the notification prompt", prompt >= 0 && prompt < note);

        final String note2 =
                read("src/main/java/eu/siacs/conversations/ui/chatrix/FullScreenCallNote.java");
        for (final String text :
                new String[] {
                    "R.string.pref_fullscreen_notification)",
                    "R.string.pref_fullscreen_notification_summary)",
                    "R.string.allow,",
                    "R.string.cancel,",
                    "Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT"
                }) {
            Assert.assertTrue(text, note2.contains(text));
        }
    }

    /**
     * Every language the app offers has the dialog's texts: from upstream's strings.xml or from
     * our chatrix_upstream.xml (2026-12-14: 14 languages showed the dialog in English).
     */
    @Test
    public void dialogTextsInEveryOfferedLanguage() throws IOException {
        final String[] keys = {
            "pref_fullscreen_notification", "pref_fullscreen_notification_summary", "allow", "cancel"
        };
        final Matcher tag =
                Pattern.compile("android:name=\"([^\"]+)\"")
                        .matcher(read("src/main/res/xml/locales_config.xml"));
        final List<String> missing = new ArrayList<>();
        int languages = 0;
        while (tag.find()) {
            final String[] parts = tag.group(1).split("-");
            if (parts[0].equals("en")) {
                continue; // values/ is English
            }
            ++languages;
            final Path dir =
                    Paths.get(
                            "src/main/res/values-"
                                    + parts[0]
                                    + (parts.length > 1 ? "-r" + parts[1] : ""));
            final StringBuilder texts = new StringBuilder(read(dir.resolve("strings.xml").toString()));
            final Path ours = dir.resolve("chatrix_upstream.xml");
            if (Files.exists(ours)) {
                texts.append(read(ours.toString()));
            }
            for (final String key : keys) {
                if (!texts.toString().contains("<string name=\"" + key + "\">")) {
                    missing.add(dir.getFileName() + " " + key);
                }
            }
        }
        Assert.assertTrue("locales_config read", languages >= 39);
        Assert.assertEquals("dialog texts missing", List.of(), missing);
    }

    private static String read(final String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }
}
