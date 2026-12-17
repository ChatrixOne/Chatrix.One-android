package eu.siacs.conversations.ui.chatrix;

import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: the quick reactions above the message menu (accessibility check 2026-12-16, A4).
 * 48 dp tall touch areas, the row as wide as before, and emojis that stay inside their circle at
 * the largest system font.
 */
public class ReactionHeaderTest {

    private static final float DENSITY = 2.75f; // 440 dpi

    @Test
    public void normalFontKeepsTheEmojiSize() {
        Assert.assertEquals(22 * DENSITY, ReactionHeader.emojiPx(22 * DENSITY, DENSITY), 0.01f);
    }

    @Test
    public void largestFontStopsAtTheCap() {
        Assert.assertEquals(
                ReactionHeader.EMOJI_MAX_DP * DENSITY,
                ReactionHeader.emojiPx(2.0f * 22 * DENSITY, DENSITY),
                0.01f);
    }

    @Test
    public void cappedEmojiFitsItsCircle() {
        // an emoji glyph is about 1.2 times as wide as its text size
        Assert.assertTrue(ReactionHeader.EMOJI_MAX_DP * 1.2f <= ReactionHeader.CIRCLE_DP);
    }

    @Test
    public void touchAreaIs48dpTallAndTheRowKeepsItsWidth() {
        Assert.assertTrue(ReactionHeader.CELL_HEIGHT_DP >= 48);
        // cx1.8: 38 dp cells with 1 dp margins on both sides = 40 dp each, 7 in a row
        Assert.assertEquals(40, ReactionHeader.CELL_WIDTH_DP);
    }
}
