package eu.siacs.conversations.ui.chatrix;

import java.util.Collection;
import java.util.Iterator;

/**
 * Chatrix.One: the emojis in a reaction notification line. A contact can add hundreds of different
 * emojis in one stanza (audit 2026-12, S3a-1); the line shows the first {@link #MAX_SHOWN} and
 * "+N" for the rest. Upstream already lets through only single emojis (Reactions.getReactions), so
 * the count is the only thing to limit here.
 */
public final class ReactionEmojis {

    public static final int MAX_SHOWN = 5;

    private ReactionEmojis() {}

    /** "😀 👍 ❤️" for up to five, "😀 👍 ❤️ 🎉 🔥 +3" for eight. Order as given. */
    public static String shown(final Collection<String> emojis) {
        final StringBuilder line = new StringBuilder();
        final Iterator<String> it = emojis.iterator();
        for (int i = 0; i < MAX_SHOWN && it.hasNext(); i++) {
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(it.next());
        }
        final int rest = emojis.size() - MAX_SHOWN;
        if (rest > 0) {
            line.append(" +").append(rest);
        }
        return line.toString();
    }
}
