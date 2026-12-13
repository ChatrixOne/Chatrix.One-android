package eu.siacs.conversations.ui.chatrix;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One (security review S4-7): our code must not use java.nio.file. It only exists from
 * Android 8 (API 26), the app runs from Android 6 (minSdk 23), and the build's desugaring does not
 * cover it: on Android 6 and 7 the call is an Error that crashes the app. Use java.io instead.
 * The same for CharSequence.chars()/codePoints() (Android 7). Other APIs above minSdk are found by
 * the release check (notes/release/check-apk.py) in the APK.
 */
public class OldAndroidApisTest {

    @Test
    public void ourCodeDoesNotUseJavaNioFile() throws IOException {
        Assert.assertEquals(
                "java.nio.file needs Android 8",
                List.of(),
                linesWith("java.nio.file", ".toPath()"));
    }

    /**
     * CharSequence.chars() and codePoints() need Android 7 (API 24) and desugaring does not cover
     * them: LinkPreviewRules used chars() and would have crashed on Android 6 (release check,
     * 2026-12-13). Loop over charAt() instead.
     */
    @Test
    public void ourCodeDoesNotUseCharStreams() throws IOException {
        Assert.assertEquals(
                "chars() and codePoints() need Android 7",
                List.of(),
                linesWith(".chars()", ".codePoints()"));
    }

    /** "File.java:line" for each line of our code (comments left out) holding one of the words. */
    private static List<String> linesWith(final String... words) throws IOException {
        final File dir =
                new File(
                        System.getProperty("user.dir"),
                        "src/main/java/eu/siacs/conversations/ui/chatrix");
        Assert.assertTrue("sources not found at " + dir, dir.isDirectory());
        final File[] files = dir.listFiles((d, name) -> name.endsWith(".java"));
        Assert.assertNotNull(files);
        Assert.assertTrue(files.length > 10);
        final List<String> found = new ArrayList<>();
        for (final File file : files) {
            final List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); ++i) {
                final String code = lines.get(i).replaceFirst("//.*$", "");
                for (final String word : words) {
                    if (code.contains(word)) {
                        found.add(file.getName() + ":" + (i + 1));
                        break;
                    }
                }
            }
        }
        return found;
    }
}
