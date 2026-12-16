package eu.siacs.conversations.ui.chatrix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Random;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: many reactions filled several rows under a message (user, 2026-12-16). Now one row,
 * then "+N"; your own reactions always stay in the row.
 */
public class ReactionRowTest {

    private static final int GAP = 6, ADD = 44, PLUS = 46;

    private static int[] same(final int n, final int w) {
        final int[] a = new int[n];
        Arrays.fill(a, w);
        return a;
    }

    private static int count(final boolean[] shown) {
        int c = 0;
        for (final boolean s : shown) {
            if (s) c++;
        }
        return c;
    }

    @Test
    public void allFitAllShown() {
        final boolean[] shown = ReactionRow.fit(same(3, 44), new boolean[3], GAP, ADD, PLUS, 388);
        Assert.assertEquals(3, count(shown));
    }

    @Test
    public void exactlyFittingRowNeedsNoPlus() {
        // 5 chips + add: 5 * 44 + 44 + 5 gaps = 294
        Assert.assertEquals(
                5, count(ReactionRow.fit(same(5, 44), new boolean[5], GAP, ADD, PLUS, 294)));
        Assert.assertEquals(
                3, count(ReactionRow.fit(same(5, 44), new boolean[5], GAP, ADD, PLUS, 293)));
    }

    @Test
    public void tenOnNormalPhoneShowsFirstFive() {
        final boolean[] shown =
                ReactionRow.fit(same(10, 44), new boolean[10], GAP, ADD, PLUS, 388);
        Assert.assertArrayEquals(
                new boolean[] {true, true, true, true, true, false, false, false, false, false},
                shown);
    }

    @Test
    public void ownReactionMovesIntoTheRow() {
        final boolean[] ours = new boolean[10];
        ours[9] = true;
        final boolean[] shown = ReactionRow.fit(same(10, 44), ours, GAP, ADD, PLUS, 388);
        Assert.assertArrayEquals(
                new boolean[] {true, true, true, true, false, false, false, false, false, true},
                shown);
    }

    @Test
    public void sentMessageWithoutAddChipFitsMore() {
        Assert.assertEquals(
                6, count(ReactionRow.fit(same(10, 44), new boolean[10], GAP, 0, PLUS, 388)));
    }

    @Test
    public void tinyRowShowsNoChipButNeverThrows() {
        Assert.assertEquals(
                0, count(ReactionRow.fit(same(10, 44), new boolean[10], GAP, ADD, PLUS, 20)));
        Assert.assertEquals(0, ReactionRow.fit(new int[0], new boolean[0], GAP, ADD, PLUS, 0).length);
    }

    /** Random rows: what is shown always fits, the others are the first ones, ours come first. */
    @Test
    public void randomRowsKeepTheRules() {
        final Random random = new Random(20261216);
        for (int run = 0; run < 20_000; run++) {
            final int n = random.nextInt(40);
            final int[] widths = new int[n];
            final boolean[] ours = new boolean[n];
            long total = -GAP;
            for (int i = 0; i < n; i++) {
                widths[i] = 30 + random.nextInt(60);
                ours[i] = random.nextInt(6) == 0;
                total += widths[i] + GAP;
            }
            final int add = random.nextBoolean() ? ADD : 0;
            if (add > 0) total += GAP + add;
            final int avail = random.nextInt(600);
            final boolean[] shown = ReactionRow.fit(widths, ours, GAP, add, PLUS, avail);
            if (n > 0 && total <= avail) {
                Assert.assertEquals(n, count(shown));
                continue;
            }
            if (n == 0) continue;
            long used = PLUS + (add > 0 ? GAP + add : 0);
            boolean gap = false;
            for (int i = 0; i < n; i++) {
                if (shown[i]) used += widths[i] + GAP;
                if (!ours[i]) {
                    if (!shown[i]) gap = true;
                    else Assert.assertFalse("others must be the first ones", gap);
                }
            }
            // narrower than "+N" and the add chip together: no reaction chip, nothing else to do
            Assert.assertTrue("row overflows: " + used + " > " + avail, used <= avail || count(shown) == 0);
            for (int i = 0; i < n; i++) {
                if (!ours[i] && shown[i]) {
                    for (int j = 0; j < n; j++) {
                        // an own chip that is hidden would not have fitted even before the others
                        if (ours[j] && !shown[j]) {
                            Assert.assertTrue(widths[j] + GAP > avail - PLUS - (add > 0 ? GAP + add : 0) - ownShown(widths, ours, shown, j));
                        }
                    }
                }
            }
        }
    }

    private static long ownShown(final int[] widths, final boolean[] ours, final boolean[] shown, final int before) {
        long s = 0;
        for (int i = 0; i < before; i++) {
            if (ours[i] && shown[i]) s += widths[i] + GAP;
        }
        return s;
    }

    @Test
    public void messageListUsesTheRow() throws IOException {
        final String source =
                new String(
                        Files.readAllBytes(
                                Paths.get(
                                        "src/main/java/eu/siacs/conversations/ui/adapter/MessageAdapter.java")),
                        StandardCharsets.UTF_8);
        final int lastBind = source.lastIndexOf("BindingAdapters.setReactionsOn");
        final int hook = source.indexOf("ReactionRow.apply(", lastBind);
        final int status = source.indexOf("displayStatus(viewHolder, message, bubbleColor);", lastBind);
        Assert.assertTrue("ReactionRow.apply missing after the chips are built", lastBind > 0 && hook > lastBind && hook < status);
    }
}
