package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;
import com.google.android.material.color.MaterialColors;
import com.google.common.collect.ImmutableSet;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Conversational;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.entities.Transferable;
import eu.siacs.conversations.utils.MessageUtils;
import im.conversations.android.xmpp.model.reactions.Restrictions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** Chatrix.One quick gestures: which action a gesture triggers and whether a message allows it. */
public final class QuickActions {

    public enum Action {
        QUOTE,
        REACT,
        COPY,
        EDIT,
        SHARE,
        NONE;

        static Action of(final String value) {
            if (value == null) {
                return NONE;
            }
            try {
                return Action.valueOf(value.toUpperCase(java.util.Locale.ROOT));
            } catch (final IllegalArgumentException e) {
                return NONE;
            }
        }
    }

    public static final String PREF_SWIPE_LEFT = "chatrix_swipe_left";
    public static final String PREF_SWIPE_RIGHT = "chatrix_swipe_right";
    public static final String PREF_DOUBLE_TAP = "chatrix_double_tap";
    public static final String PREF_QUICK_EMOJI = "chatrix_quick_emoji";

    public static final String DEFAULT_EMOJI = "👍"; // 👍

    /** Emojis shown at the top of the long-press menu. */
    public static final List<String> MENU_EMOJIS =
            Arrays.asList(
                    "👍", // 👍
                    "👎", // 👎
                    "❤️", // ❤️
                    "😂", // 😂
                    "😮", // 😮
                    "😢", // 😢
                    "🙏" // 🙏
                    );

    private QuickActions() {}

    private static SharedPreferences prefs(final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static Action swipeLeft(final Context context) {
        return Action.of(prefs(context).getString(PREF_SWIPE_LEFT, "quote"));
    }

    public static Action swipeRight(final Context context) {
        return Action.of(prefs(context).getString(PREF_SWIPE_RIGHT, "react"));
    }

    public static Action doubleTap(final Context context) {
        return Action.of(prefs(context).getString(PREF_DOUBLE_TAP, "copy"));
    }

    public static String quickEmoji(final Context context) {
        final String emoji = prefs(context).getString(PREF_QUICK_EMOJI, DEFAULT_EMOJI);
        return emoji == null || emoji.isEmpty() ? DEFAULT_EMOJI : emoji;
    }

    public static void setQuickEmoji(final Context context, final String emoji) {
        if (emoji != null && !emoji.isEmpty()) {
            prefs(context).edit().putString(PREF_QUICK_EMOJI, emoji).apply();
        }
    }

    /** Same pre-conditions the context menu applies before showing any option. */
    private static boolean baseConditions(final Message m) {
        if (m == null
                || m.getType() == Message.TYPE_STATUS
                || m.getType() == Message.TYPE_RTP_SESSION) {
            return false;
        }
        if (m.getEncryption() == Message.ENCRYPTION_AXOLOTL_NOT_FOR_THIS_DEVICE
                || m.getEncryption() == Message.ENCRYPTION_AXOLOTL_FAILED) {
            return false;
        }
        final Transferable t = m.getTransferable();
        return !(m.getStatus() == Message.STATUS_RECEIVED
                && t != null
                && (t.getStatus() == Transferable.STATUS_CANCELLED
                        || t.getStatus() == Transferable.STATUS_FAILED));
    }

    public static boolean canCopy(final Message m) {
        if (!baseConditions(m)) {
            return false;
        }
        final boolean encrypted =
                m.getEncryption() == Message.ENCRYPTION_DECRYPTION_FAILED
                        || m.getEncryption() == Message.ENCRYPTION_PGP;
        return !m.isFileOrImage()
                && !encrypted
                && !m.isGeoUri()
                && !m.treatAsDownloadable()
                && !MessageUtils.unInitiatedButKnownSize(m)
                && m.getTransferable() == null;
    }

    public static boolean canQuote(final Message m) {
        if (!canCopy(m)) {
            return false;
        }
        final boolean showError =
                m.getStatus() == Message.STATUS_SEND_FAILED
                        && m.getErrorMessage() != null
                        && !Message.ERROR_MESSAGE_CANCELLED.equals(m.getErrorMessage());
        return !showError && !MessageUtils.prepareQuote(m).isEmpty();
    }

    /** Reactions are possible on this message at all (adding or removing). */
    private static boolean reactionConditions(final Message m) {
        if (!baseConditions(m)) {
            return false;
        }
        if (!(m.getConversation() instanceof Conversation c)) {
            return false;
        }
        final boolean singleOrOccupantId =
                c.getMode() == Conversational.MODE_SINGLE
                        || (c.getMucOptions().occupantId() && c.getMucOptions().participating());
        return m.getStatus() != Message.STATUS_SEND_FAILED && !m.isDeleted() && singleOrOccupantId;
    }

    /**
     * Same conditions as "Add reaction" in the context menu: a new reaction is possible, also
     * within the group's limit of reactions per person.
     */
    public static boolean canReact(final Message m) {
        return reactionConditions(m) && Restrictions.reactionsPerUserRemaining(m);
    }

    /**
     * The quick reaction toggles: adding needs room under the group's limit and an emoji the group
     * allows; removing our own reaction needs neither.
     */
    public static boolean canToggle(final Message m, final String emoji) {
        if (!reactionConditions(m)) { // also covers a missing message
            return false;
        }
        return canToggle(
                true,
                m.getAggregatedReactions().ourReactions.contains(emoji),
                Restrictions.reactionsPerUserRemaining(m),
                isAllowedEmoji(allowedEmojis(m), emoji));
    }

    static boolean canToggle(
            final boolean conditions,
            final boolean ours,
            final boolean roomForMore,
            final boolean allowed) {
        return conditions && (ours || (roomForMore && allowed));
    }

    /** Longest list entry we show: emojis with skin tones or joined parts fit, junk does not. */
    static final int MAX_EMOJI_CHARS = 16;

    /** Upstream's AddReactionDialog: a list this short is the whole choice (no "more"). */
    static final int CLOSED_CHOICE_MAX = 6;

    /**
     * The emojis a group allows for reactions, as its server announces them; null in one-to-one
     * chats and when any emoji may be used. An empty list counts as "any" here, as in upstream's
     * AddReactionDialog (upstream's sending refuses everything then and says so).
     */
    @Nullable
    public static Collection<String> allowedEmojis(final Message m) {
        if (m == null
                || !(m.getConversation() instanceof Conversation c)
                || c.getMode() != Conversational.MODE_MULTI) {
            return null;
        }
        final Collection<String> list = c.getMucOptions().getReactionsRestrictions().allowList();
        return list == null || list.isEmpty() ? null : list;
    }

    static boolean isAllowedEmoji(@Nullable final Collection<String> allowed, final String emoji) {
        return allowed == null || allowed.contains(emoji);
    }

    /** No "more" and no keyboard: the group's short list is all there is to pick from. */
    public static boolean closedChoice(@Nullable final Collection<String> allowed) {
        return allowed != null && allowed.size() <= CLOSED_CHOICE_MAX;
    }

    /**
     * The emoji row of the message menu: ours where the group allows them, then the group's own
     * emojis, at most as many as ours. List entries come from a server: empty, null or long ones
     * are skipped, and at most a few hundred are looked at.
     */
    public static List<String> rowEmojis(@Nullable final Collection<String> allowed) {
        if (allowed == null) {
            return MENU_EMOJIS;
        }
        final LinkedHashSet<String> usable = new LinkedHashSet<>();
        int looked = 0;
        for (final String emoji : allowed) {
            if (++looked > 500) {
                break;
            }
            if (emoji != null && !emoji.isEmpty() && emoji.length() <= MAX_EMOJI_CHARS) {
                usable.add(emoji);
            }
        }
        final LinkedHashSet<String> row = new LinkedHashSet<>();
        for (final String emoji : MENU_EMOJIS) {
            if (usable.contains(emoji)) {
                row.add(emoji);
            }
        }
        for (final String emoji : usable) {
            if (row.size() >= MENU_EMOJIS.size()) {
                break;
            }
            row.add(emoji);
        }
        return new ArrayList<>(row);
    }

    /** Same conditions as "Correct message" in the context menu: our own, correctable message. */
    public static boolean canEdit(final Message m) {
        if (!baseConditions(m)) {
            return false;
        }
        if (!(m.getConversation() instanceof Conversation c)) {
            return false;
        }
        final boolean showError =
                m.getStatus() == Message.STATUS_SEND_FAILED
                        && m.getErrorMessage() != null
                        && !Message.ERROR_MESSAGE_CANCELLED.equals(m.getErrorMessage());
        final boolean singleOrOccupantId =
                c.getMode() == Conversational.MODE_SINGLE
                        || (c.getMucOptions().occupantId() && c.getMucOptions().participating());
        return !showError
                && m.getStatus() != Message.STATUS_RECEIVED
                && m.acceptMessageCorrection()
                && singleOrOccupantId;
    }

    /** Same conditions as "Share with" in the context menu. */
    public static boolean canShare(final Message m) {
        if (!baseConditions(m)) {
            return false;
        }
        final Transferable t = m.getTransferable();
        if (m.isFileOrImage()) {
            final boolean receiving = m.getStatus() == Message.STATUS_RECEIVED && t != null;
            return !m.isDeleted() && !receiving;
        }
        return m.getType() == Message.TYPE_TEXT
                && !m.treatAsDownloadable()
                && !MessageUtils.unInitiatedButKnownSize(m)
                && t == null;
    }

    public static boolean isAllowed(final Context context, final Action action, final Message m) {
        return switch (action) {
            case QUOTE -> canQuote(m);
            case REACT -> canToggle(m, quickEmoji(context));
            case COPY -> canCopy(m);
            case EDIT -> canEdit(m);
            case SHARE -> canShare(m);
            case NONE -> false;
        };
    }

    /** Toggle: adds the emoji to our reactions, or removes it if it is already there. */
    public static Collection<String> toggle(final Message message, final String emoji) {
        final var ours = new LinkedHashSet<>(message.getAggregatedReactions().ourReactions);
        if (!ours.remove(emoji)) {
            ours.add(emoji);
        }
        return ImmutableSet.copyOf(ours);
    }

    @Nullable
    public static Drawable icon(final Context context, final Action action) {
        final Drawable drawable =
                switch (action) {
                    case QUOTE -> ContextCompat.getDrawable(context, R.drawable.ic_reply_24dp);
                    case COPY -> ContextCompat.getDrawable(context, R.drawable.ic_chatrix_copy_24dp);
                    case EDIT -> ContextCompat.getDrawable(context, R.drawable.ic_edit_24dp);
                    case SHARE -> ContextCompat.getDrawable(context, R.drawable.ic_share_24dp);
                    case REACT -> new EmojiDrawable(quickEmoji(context));
                    case NONE -> null;
                };
        if (drawable != null && action != Action.REACT) {
            drawable.mutate()
                    .setTint(
                            MaterialColors.getColor(
                                    context,
                                    androidx.appcompat.R.attr.colorPrimary,
                                    0xff00a87a));
        }
        return drawable;
    }

    /** Draws a single emoji, used as the reveal icon when swiping to react. */
    public static final class EmojiDrawable extends Drawable {
        private final String emoji;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public EmojiDrawable(final String emoji) {
            this.emoji = emoji;
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect b = getBounds();
            paint.setTextSize(b.height() * 0.9f);
            final Paint.FontMetrics fm = paint.getFontMetrics();
            final float baseline = b.exactCenterY() - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(emoji, b.exactCenterX(), baseline, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Copies text marked as sensitive (Android 13+): the system clipboard preview hides it and
     * keyboards with a clipboard history are asked not to keep it. False if there is no clipboard.
     */
    public static boolean copySensitive(
            final Context context, final CharSequence label, final String text) {
        final android.content.ClipboardManager clipboard =
                context.getSystemService(android.content.ClipboardManager.class);
        if (clipboard == null) {
            return false;
        }
        final android.content.ClipData clip = android.content.ClipData.newPlainText(label, text);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            final android.os.PersistableBundle extras = new android.os.PersistableBundle();
            extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        return true;
    }
}
