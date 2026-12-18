package eu.siacs.conversations.ui.chatrix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Assert;
import org.junit.Test;

/**
 * Accessibility check 2026-12 (A2): white text on the bright brand green was below 4.5:1 (own
 * bubble, "Today", "Start chat", unread badges, buttons). The user picked option A: fills with
 * white text use the deep green #007A59; in the dark theme buttons, switches and links stay bright
 * #00C896 with dark text. This test reads the real palette, so a later colour change that makes
 * any theme text hard to read fails here.
 */
public class ThemeContrastTest {

    private static final String COLORS = "src/conversations/res/values/colors-themed.xml";

    /** Text colour, background colour: normal-size text needs 4.5:1 (WCAG 2 AA). */
    private static final String[][] TEXT_PAIRS = {
        {"onPrimary", "primary"},
        {"onPrimaryContainer", "primaryContainer"},
        {"onSecondary", "secondary"},
        {"onSecondaryContainer", "secondaryContainer"},
        {"onTertiary", "tertiary"},
        {"onTertiaryContainer", "tertiaryContainer"},
        {"onError", "error"},
        {"onErrorContainer", "errorContainer"},
        {"onBackground", "background"},
        {"onSurface", "surface"},
        {"onSurfaceVariant", "surfaceVariant"},
        {"onSurfaceVariant", "surface"},
        {"primary", "surface"}, // links, focused field labels, text buttons
        {"tertiary", "surface"},
        {"error", "surface"},
        {"inverseOnSurface", "inverseSurface"},
        {"inversePrimary", "inverseSurface"}, // snackbar action
    };

    /**
     * Known gap, not part of pick A: the dark theme's snackbar action (#00A87A on #E2E8F0) is
     * 2.48:1. Remove the entry once it is fixed, so the test then guards it too.
     */
    private static final String KNOWN_GAP = "dark_inversePrimary";

    @Test
    public void everyThemeTextIsReadable() throws IOException {
        final String palette = read(COLORS);
        final List<String> low = new ArrayList<>();
        for (final String theme : new String[] {"light", "dark"}) {
            for (final String[] pair : TEXT_PAIRS) {
                final String text = theme + "_" + pair[0];
                if (text.equals(KNOWN_GAP)) {
                    continue;
                }
                final double ratio =
                        ReadTicksTest.contrast(
                                color(palette, text), color(palette, theme + "_" + pair[1]));
                if (ratio < 4.5) {
                    low.add(String.format("%s on %s_%s: %.2f", text, theme, pair[1], ratio));
                }
            }
        }
        Assert.assertTrue("too low: " + low, low.isEmpty());
    }

    /** The user's picks: deep green fills with white text, and a bright dark-theme primary. */
    @Test
    public void pickAStays() throws IOException {
        final String palette = read(COLORS);
        for (final String fill :
                new String[] {
                    "light_primary",
                    "light_primaryContainer",
                    "light_tertiary",
                    "light_tertiaryContainer",
                    "dark_primaryContainer",
                    "dark_tertiaryContainer"
                }) {
            Assert.assertEquals(fill, 0x007A59, color(palette, fill));
        }
        Assert.assertEquals("dark buttons stay bright", 0x00C896, color(palette, "dark_primary"));
        Assert.assertEquals("with dark text", 0x00382A, color(palette, "dark_onPrimary"));
    }

    private static int color(final String palette, final String name) {
        final Matcher m =
                Pattern.compile("<color name=\"md_theme_" + name + "\">#([0-9A-Fa-f]{6})</color>")
                        .matcher(palette);
        Assert.assertTrue(name + " missing in " + COLORS, m.find());
        return Integer.parseInt(m.group(1), 16);
    }

    private static String read(final String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }
}
