package eu.siacs.conversations.ui.chatrix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: the message box has one look (white/dark card, ink text, green cursor). Upstream's
 * colours that follow "Colorful chat bubbles" were left below an early return, and ran (and could
 * crash on requireContext()) exactly when there was no screen (ultrareview 2026-11-27, nit 9).
 * Reads app resources, so it is checked in the source, not under Robolectric.
 */
public class InputColorsTest {

    @Test
    public void oneLookAndNothingWithoutAScreen() throws IOException {
        final String source =
                new String(
                        Files.readAllBytes(
                                Paths.get(
                                        "src/main/java/eu/siacs/conversations/ui/ConversationFragment.java")),
                        StandardCharsets.UTF_8);
        final int start = source.indexOf("private void setTextInputColors() {");
        final int end = source.indexOf("private static void setTextCursorDrawable(", start);
        Assert.assertTrue("method not found", start >= 0 && end > start);
        final String body = source.substring(start, end).replaceAll("(?m)^\\s*//.*$", "");
        final String code = body.replaceAll("\\s+", " ");
        Assert.assertTrue(
                "returns first when there is no screen",
                code.startsWith(
                        "private void setTextInputColors() { if (getActivity() == null) { return; }"));
        Assert.assertEquals("one early return only", 1, count(code, "return;"));
        Assert.assertTrue(code.contains("R.drawable.cursor_chatrix"));
        Assert.assertTrue(code.contains("setBackgroundTintList(null)"));
        for (final String upstream :
                new String[] {"colorfulChatBubbles", "requireContext()", "BubbleColor", "cursor_on_"}) {
            Assert.assertFalse("upstream colours left: " + upstream, code.contains(upstream));
        }
    }

    private static int count(final String text, final String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) {
            ++n;
        }
        return n;
    }
}
