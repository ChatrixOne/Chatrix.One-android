package eu.siacs.conversations.ui.chatrix;

import eu.siacs.conversations.entities.Message;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: a group that allows only some reaction emojis gets only those offered in the
 * message menu and by the quick reaction, as upstream's AddReactionDialog does. The list comes
 * from the group's server, so it is treated as outside input.
 */
public class GroupEmojiListTest {

    @Test
    public void withoutAListOurRowAndEveryEmoji() {
        Assert.assertEquals(QuickActions.MENU_EMOJIS, QuickActions.rowEmojis(null));
        Assert.assertFalse(QuickActions.closedChoice(null));
        Assert.assertTrue(QuickActions.isAllowedEmoji(null, "🦄"));
    }

    @Test
    public void aShortListIsTheWholeChoice() {
        final List<String> allowed = Arrays.asList("🦆", "👍", "🎉");
        Assert.assertEquals(Arrays.asList("👍", "🦆", "🎉"), QuickActions.rowEmojis(allowed));
        Assert.assertTrue(QuickActions.closedChoice(allowed));
        Assert.assertTrue(QuickActions.isAllowedEmoji(allowed, "🦆"));
        Assert.assertFalse(QuickActions.isAllowedEmoji(allowed, "❤️"));
        // upstream's limit: 6 is still closed, 7 is not
        Assert.assertTrue(QuickActions.closedChoice(Collections.nCopies(6, "👍")));
        Assert.assertFalse(QuickActions.closedChoice(Collections.nCopies(7, "👍")));
    }

    @Test
    public void aLongListKeepsOursFirstThenFillsTheRow() {
        final List<String> allowed =
                Arrays.asList("🦆", "🎉", "❤️", "🔥", "👍", "🌈", "🍕", "🚀", "⭐", "🎈");
        final List<String> row = QuickActions.rowEmojis(allowed);
        Assert.assertEquals(QuickActions.MENU_EMOJIS.size(), row.size());
        Assert.assertEquals(Arrays.asList("👍", "❤️", "🦆", "🎉", "🔥", "🌈", "🍕"), row);
        Assert.assertFalse(QuickActions.closedChoice(allowed));
    }

    @Test
    public void junkFromTheServerIsNotShown() {
        final StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 100_000; ++i) {
            huge.append('x');
        }
        final List<String> allowed =
                Arrays.asList(
                        null, "", "12345678901234567", huge.toString(), "👍", "👍", "👨‍👩‍👧‍👦");
        Assert.assertEquals(Arrays.asList("👍", "👨‍👩‍👧‍👦"), QuickActions.rowEmojis(allowed));
    }

    @Test(timeout = 5_000)
    public void aHugeListIsLookedAtOnlyInPart() {
        final List<String> allowed = new ArrayList<>(Collections.nCopies(1_000_000, ""));
        allowed.add("👍");
        Assert.assertTrue(QuickActions.rowEmojis(allowed).isEmpty());
        Assert.assertFalse(QuickActions.closedChoice(allowed));
    }

    @Test
    public void randomListsGiveAShortRowOfListedEmojis() {
        final Random random = new Random(20261214);
        final String[] parts = {"👍", "❤️", "🦆", "x", "", "‍", "🏽", "\u0000", "abc"};
        for (int i = 0; i < 20_000; ++i) {
            final List<String> allowed = new ArrayList<>();
            final int size = random.nextInt(12);
            for (int j = 0; j < size; ++j) {
                final StringBuilder entry = new StringBuilder();
                final int length = random.nextInt(6);
                for (int k = 0; k < length; ++k) {
                    entry.append(parts[random.nextInt(parts.length)]);
                }
                allowed.add(random.nextInt(20) == 0 ? null : entry.toString());
            }
            final List<String> row = QuickActions.rowEmojis(allowed);
            Assert.assertTrue(row.size() <= QuickActions.MENU_EMOJIS.size());
            Assert.assertEquals("no duplicates", row.size(), new HashSet<>(row).size());
            for (final String emoji : row) {
                Assert.assertTrue(allowed.contains(emoji));
                Assert.assertTrue(QuickActions.isAllowedEmoji(allowed, emoji));
                Assert.assertFalse(emoji.isEmpty());
                Assert.assertTrue(emoji.length() <= QuickActions.MAX_EMOJI_CHARS);
            }
        }
    }

    @Test
    public void quickReactionAddsOnlyAllowedButCanAlwaysTakeBack() {
        // conditions, ours, room for more, allowed
        Assert.assertTrue(QuickActions.canToggle(true, false, true, true));
        Assert.assertFalse("not allowed", QuickActions.canToggle(true, false, true, false));
        Assert.assertFalse("group limit", QuickActions.canToggle(true, false, false, true));
        Assert.assertTrue("take back", QuickActions.canToggle(true, true, false, false));
        Assert.assertFalse("no reactions here", QuickActions.canToggle(false, true, true, true));
    }

    @Test
    public void noMessageNoQuickReaction() {
        // CI 49338034429: the group check read a missing message before checking it
        Assert.assertFalse(QuickActions.canToggle((Message) null, "👍"));
        Assert.assertNull(QuickActions.allowedEmojis(null));
    }

    @Test
    public void menuAndQuickReactionUseTheGroupList() throws IOException {
        final String header =
                read("src/main/java/eu/siacs/conversations/ui/chatrix/ReactionHeader.java");
        Assert.assertTrue(header.contains("QuickActions.rowEmojis(allowed)"));
        Assert.assertFalse(header.contains(": QuickActions.MENU_EMOJIS)"));
        final int closed = header.indexOf("if (QuickActions.closedChoice(allowed))");
        Assert.assertTrue("no more/keyboard for a short list", closed >= 0);
        Assert.assertTrue(closed < header.indexOf("R.layout.chatrix_reaction_actions"));
        final String actions =
                read("src/main/java/eu/siacs/conversations/ui/chatrix/QuickActions.java");
        Assert.assertTrue(actions.contains("isAllowedEmoji(allowedEmojis(m), emoji)"));
        Assert.assertTrue(actions.contains("list == null || list.isEmpty() ? null : list"));
    }

    private static String read(final String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }
}
