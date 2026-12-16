package eu.siacs.conversations.ui.chatrix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: a contact could add hundreds of emojis in one reaction and the notification listed
 * them all (audit 2026-12, S3a-1). Now at most five, then "+N".
 */
public class ReactionEmojisTest {

    private static List<String> emojis(final int count) {
        final List<String> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new String(Character.toChars(0x1F600 + i))); // distinct emojis
        }
        return list;
    }

    @Test
    public void noneIsEmpty() {
        Assert.assertEquals("", ReactionEmojis.shown(Collections.emptyList()));
    }

    @Test
    public void upToFiveAllShown() {
        Assert.assertEquals("😀", ReactionEmojis.shown(emojis(1)));
        Assert.assertEquals("😀 😁 😂 😃 😄", ReactionEmojis.shown(emojis(5)));
    }

    @Test
    public void sixShowsFivePlusOne() {
        Assert.assertEquals("😀 😁 😂 😃 😄 +1", ReactionEmojis.shown(emojis(6)));
    }

    @Test
    public void hostileManyStaysShort() {
        final String line = ReactionEmojis.shown(emojis(400));
        Assert.assertEquals("😀 😁 😂 😃 😄 +395", line);
    }

    @Test
    public void notificationUsesTheLimit() throws IOException {
        final String source =
                new String(
                        Files.readAllBytes(
                                Paths.get(
                                        "src/main/java/eu/siacs/conversations/services/NotificationService.java")),
                        StandardCharsets.UTF_8);
        final int start = source.indexOf("public void pushReaction(");
        final int end = source.indexOf("private void postReactions(", start);
        Assert.assertTrue("pushReaction not found", start > 0 && end > start);
        final String body = source.substring(start, end);
        Assert.assertTrue(body.contains("ReactionEmojis.shown(added)"));
        Assert.assertFalse(body.contains("Joiner.on(' ').join(added)"));
    }
}
