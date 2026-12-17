package eu.siacs.conversations.ui.chatrix;

import android.widget.ImageView;
import androidx.annotation.StringRes;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Message;

/**
 * Chatrix.One: spoken names for the small status icons next to the time (accessibility check
 * 2026-12-16, A3). Upstream draws the ticks, lock and pencil without a description, so TalkBack
 * does not say whether a message was sent, delivered or read. The bubble is one TalkBack stop;
 * these names are read with its text and time.
 */
public final class StatusLabels {

    private StatusLabels() {}

    /** The name of the tick for a sent message's status, or 0 when no tick is shown. */
    @StringRes
    static int tick(final int status, final boolean cancelled) {
        return switch (status) {
            case Message.STATUS_WAITING -> R.string.waiting;
            case Message.STATUS_UNSEND -> R.string.sending;
            case Message.STATUS_SEND -> R.string.chatrix_status_sent;
            case Message.STATUS_SEND_RECEIVED -> R.string.chatrix_status_delivered;
            case Message.STATUS_SEND_DISPLAYED -> R.string.chatrix_status_read;
            case Message.STATUS_SEND_FAILED -> cancelled ? R.string.cancelled : R.string.send_failed;
            case Message.STATUS_OFFERED -> R.string.offering;
            default -> 0;
        };
    }

    /** The name of the lock icon, or 0 for an unencrypted message (no icon). */
    @StringRes
    static int security(final int encryption, final boolean verified) {
        if (encryption == Message.ENCRYPTION_NONE) {
            return 0;
        }
        if (verified) {
            return R.string.chatrix_status_verified;
        }
        return switch (encryption) {
            case Message.ENCRYPTION_AXOLOTL,
                    Message.ENCRYPTION_AXOLOTL_NOT_FOR_THIS_DEVICE,
                    Message.ENCRYPTION_AXOLOTL_FAILED ->
                    R.string.encrypted_with_omemo;
            case Message.ENCRYPTION_PGP,
                    Message.ENCRYPTION_DECRYPTED,
                    Message.ENCRYPTION_DECRYPTION_FAILED ->
                    R.string.encrypted_with_openpgp;
            default -> R.string.chatrix_status_encrypted;
        };
    }

    /** Names the tick of a sent message ({@code message} gives the cancelled case). */
    public static void tick(final ImageView view, final Message message, final int status) {
        set(
                view,
                tick(status, Message.ERROR_MESSAGE_CANCELLED.equals(message.getErrorMessage())));
    }

    public static void security(final ImageView view, final int encryption, final boolean verified) {
        set(view, security(encryption, verified));
    }

    public static void edited(final ImageView view) {
        set(view, R.string.chatrix_status_edited);
    }

    private static void set(final ImageView view, @StringRes final int name) {
        view.setContentDescription(name == 0 ? null : view.getContext().getString(name));
    }
}
