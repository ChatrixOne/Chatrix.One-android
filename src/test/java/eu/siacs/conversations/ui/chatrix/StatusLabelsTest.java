package eu.siacs.conversations.ui.chatrix;

import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Message;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import org.junit.Assert;
import org.junit.Test;

/**
 * Chatrix.One: TalkBack names the ticks, lock and pencil next to a message's time (accessibility
 * check 2026-12-16, A3). A status or encryption that upstream adds later fails here until it has
 * a name.
 */
public class StatusLabelsTest {

    @Test
    public void everySentStatusHasAName() throws IllegalAccessException {
        for (final int status : constants("STATUS_")) {
            if (status == Message.STATUS_RECEIVED) {
                continue; // received messages show no tick
            }
            Assert.assertNotEquals("no name for status " + status, 0, StatusLabels.tick(status, false));
        }
    }

    @Test
    public void sentDeliveredAndReadSoundDifferent() {
        final Set<Integer> names = new HashSet<>();
        names.add(StatusLabels.tick(Message.STATUS_SEND, false));
        names.add(StatusLabels.tick(Message.STATUS_SEND_RECEIVED, false));
        names.add(StatusLabels.tick(Message.STATUS_SEND_DISPLAYED, false));
        Assert.assertEquals(3, names.size());
        Assert.assertEquals(
                R.string.chatrix_status_read, StatusLabels.tick(Message.STATUS_SEND_DISPLAYED, false));
    }

    @Test
    public void cancelledIsNotFailed() {
        Assert.assertEquals(R.string.cancelled, StatusLabels.tick(Message.STATUS_SEND_FAILED, true));
        Assert.assertEquals(R.string.send_failed, StatusLabels.tick(Message.STATUS_SEND_FAILED, false));
    }

    @Test
    public void everyEncryptionHasAName() throws IllegalAccessException {
        for (final int encryption : constants("ENCRYPTION_")) {
            final int name = StatusLabels.security(encryption, false);
            if (encryption == Message.ENCRYPTION_NONE) {
                Assert.assertEquals(0, name);
            } else {
                Assert.assertNotEquals("no name for encryption " + encryption, 0, name);
            }
        }
        Assert.assertEquals(
                R.string.encrypted_with_omemo, StatusLabels.security(Message.ENCRYPTION_AXOLOTL, false));
        Assert.assertEquals(
                R.string.chatrix_status_verified,
                StatusLabels.security(Message.ENCRYPTION_AXOLOTL, true));
        Assert.assertEquals(0, StatusLabels.security(Message.ENCRYPTION_NONE, true));
    }

    @Test
    public void bubbleAndChatListNameTheirIcons() throws IOException {
        final String bubble = read("ui/adapter/MessageAdapter.java");
        Assert.assertTrue(bubble.contains("StatusLabels.tick(viewHolder.indicatorReceived(), message, status);"));
        Assert.assertTrue(bubble.contains("StatusLabels.security(viewHolder.indicatorSecurity(),"));
        Assert.assertTrue(bubble.contains("StatusLabels.edited(viewHolder.indicatorEdit());"));
        Assert.assertTrue(
                read("ui/adapter/ConversationAdapter.java")
                        .contains("viewHolder.binding.messageStatus, message, status);"));
    }

    private static Set<Integer> constants(final String prefix) throws IllegalAccessException {
        final Set<Integer> out = new HashSet<>();
        for (final Field f : Message.class.getFields()) {
            if (f.getName().startsWith(prefix)
                    && f.getType() == int.class
                    && Modifier.isStatic(f.getModifiers())) {
                out.add(f.getInt(null));
            }
        }
        Assert.assertFalse("no " + prefix + " constants found", out.isEmpty());
        return out;
    }

    private static String read(final String path) throws IOException {
        return new String(
                Files.readAllBytes(Paths.get("src/main/java/eu/siacs/conversations/" + path)),
                StandardCharsets.UTF_8);
    }
}
