package eu.siacs.conversations.ui.chatrix;

import eu.siacs.conversations.entities.Message;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: delivered and read ticks look different, and the light theme's own bubble is mint
 * with dark text (mockup "Read ticks" T1 + M). The contrast checks read the real colour files, so
 * a later colour change that makes text or read ticks hard to see fails here.
 */
public class ReadTicksTest {

    private static final String RES = "src/main/res/values/";
    private static final String FLAVOR_COLORS = "src/conversations/res/values/colors-themed.xml";

    @Test
    public void deliveredAndReadLookDifferent() {
        Assert.assertEquals(
                ReadTicks.Look.DELIVERED, ReadTicks.look(Message.STATUS_SEND_RECEIVED, true));
        Assert.assertEquals(
                ReadTicks.Look.DELIVERED, ReadTicks.look(Message.STATUS_SEND_RECEIVED, false));
        Assert.assertEquals(
                ReadTicks.Look.READ_ON_OWN_BUBBLE,
                ReadTicks.look(Message.STATUS_SEND_DISPLAYED, true));
        Assert.assertEquals(
                ReadTicks.Look.READ_ON_GRAY_BUBBLE,
                ReadTicks.look(Message.STATUS_SEND_DISPLAYED, false));
    }

    @Test
    public void otherStatesKeepUpstreamTicks() {
        for (final int status :
                new int[] {
                    Message.STATUS_SEND,
                    Message.STATUS_SEND_FAILED,
                    Message.STATUS_WAITING,
                    Message.STATUS_UNSEND,
                    Message.STATUS_RECEIVED
                }) {
            Assert.assertNull(String.valueOf(status), ReadTicks.look(status, true));
            Assert.assertNull(String.valueOf(status), ReadTicks.look(status, false));
        }
    }

    @Test
    public void lightOwnBubbleIsReadableMintWithClearReadTicks() throws IOException {
        final String themes = read(RES + "themes.xml");
        final String light = themes.substring(0, themes.indexOf("Theme.Conversations3.Dark\""));
        Assert.assertTrue(
                light.contains(
                        item("chatrixOwnBubble", "@color/chatrix_own_bubble_light")));
        Assert.assertTrue(
                light.contains(
                        item("chatrixOnOwnBubble", "@color/md_theme_light_onSurface")));
        Assert.assertTrue(
                light.contains(
                        item("chatrixTickReadOnOwnBubble", "@color/chatrix_brand_deep")));
        final int bubble = color(RES + "chatrix_colors.xml", "chatrix_own_bubble_light");
        final int text = color(FLAVOR_COLORS, "md_theme_light_onSurface");
        final int read = color(RES + "chatrix_colors.xml", "chatrix_brand_deep");
        final int delivered = blend(text, ReadTicks.DELIVERED_ALPHA, bubble);
        Assert.assertTrue("text " + contrast(text, bubble), contrast(text, bubble) >= 4.5);
        Assert.assertTrue("read " + contrast(read, bubble), contrast(read, bubble) >= 3.0);
        Assert.assertTrue(
                "delivered " + contrast(delivered, bubble), contrast(delivered, bubble) >= 3.0);
    }

    @Test
    public void darkOwnBubbleStaysUpstreamsWithWhiteReadTicks() throws IOException {
        final String themes = read(RES + "themes.xml");
        final String dark = themes.substring(themes.indexOf("Theme.Conversations3.Dark\""));
        Assert.assertTrue(
                dark.contains(item("chatrixOwnBubble", "?attr/colorTertiaryContainer")));
        Assert.assertTrue(
                dark.contains(
                        item("chatrixTickReadOnOwnBubble", "?attr/colorOnTertiaryContainer")));
        final int bubble = color(FLAVOR_COLORS, "md_theme_dark_tertiaryContainer");
        final int read = color(FLAVOR_COLORS, "md_theme_dark_onTertiaryContainer");
        Assert.assertTrue("read " + contrast(read, bubble), contrast(read, bubble) >= 3.0);
    }

    /** Source guard: the hooks stay, and dynamic colours keep the wallpaper's own bubble. */
    @Test
    public void hooksAndDynamicColoursStay() throws IOException {
        final String adapter =
                read("src/main/java/eu/siacs/conversations/ui/adapter/MessageAdapter.java");
        Assert.assertTrue(adapter.contains("case TERTIARY -> R.attr.chatrixOwnBubble;"));
        Assert.assertTrue(adapter.contains("case TERTIARY -> R.attr.chatrixOnOwnBubble;"));
        Assert.assertTrue(adapter.contains("ReadTicks.apply("));
        Assert.assertTrue(
                read("src/main/java/eu/siacs/conversations/ui/util/SettingsUtils.java")
                        .contains(".setThemeOverlay(R.style.ThemeOverlay_Chatrix_DynamicColors)"));
        final String overlay = read(RES + "chatrix_themes.xml");
        Assert.assertTrue(
                overlay.contains(item("chatrixOwnBubble", "?attr/colorTertiaryContainer")));
        Assert.assertTrue(
                overlay.contains(
                        item("chatrixOnOwnBubble", "?attr/colorOnTertiaryContainer")));
    }

    private static String item(final String name, final String value) {
        return "<item name=\"" + name + "\">" + value + "</item>";
    }

    private static int color(final String file, final String name) throws IOException {
        final Matcher m =
                Pattern.compile("<color name=\"" + name + "\">#([0-9A-Fa-f]{6})</color>")
                        .matcher(read(file));
        Assert.assertTrue(name + " in " + file, m.find());
        return Integer.parseInt(m.group(1), 16);
    }

    /** {@code fg} at {@code alpha}/255 over the opaque {@code bg}, as the screen shows it. */
    private static int blend(final int fg, final int alpha, final int bg) {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            final int f = (fg >> shift) & 0xff;
            final int b = (bg >> shift) & 0xff;
            out |= ((f * alpha + b * (255 - alpha) + 127) / 255) << shift;
        }
        return out;
    }

    /** WCAG 2 contrast ratio of two opaque RGB colours. */
    static double contrast(final int a, final int b) {
        final double la = luminance(a);
        final double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(final int rgb) {
        return 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
    }

    private static double channel(final int value) {
        final double c = (value & 0xff) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static String read(final String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }
}
