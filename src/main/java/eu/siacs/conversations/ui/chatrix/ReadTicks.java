package eu.siacs.conversations.ui.chatrix;

import android.content.res.ColorStateList;
import android.widget.ImageView;
import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;
import com.google.android.material.color.MaterialColors;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Message;

/**
 * Chatrix.One: in the bubble, "delivered" and "read" look different (upstream draws the same
 * double tick for both; user's pick 2026-12-14, mockup "Read ticks" T1 + M). Delivered: the
 * bubble's text colour at 60%. Read: bold, in green on gray bubbles (colorPrimary) and in
 * chatrixTickReadOnOwnBubble on the own colourful bubble (deep green on the light theme's mint,
 * white on the dark theme's green). In a private group a message counts as read only once
 * everyone has read it (upstream DisplayedManager).
 */
public final class ReadTicks {

    enum Look {
        DELIVERED,
        READ_ON_OWN_BUBBLE,
        READ_ON_GRAY_BUBBLE
    }

    /** 60% of the text colour: quiet on purpose; read ticks are bold and full colour. */
    static final int DELIVERED_ALPHA = 153;

    private ReadTicks() {}

    /** The look for this status, or null to leave upstream's ticks (sending, failed, ...). */
    @Nullable
    static Look look(final int status, final boolean ownColourfulBubble) {
        if (status == Message.STATUS_SEND_RECEIVED) {
            return Look.DELIVERED;
        }
        if (status == Message.STATUS_SEND_DISPLAYED) {
            return ownColourfulBubble ? Look.READ_ON_OWN_BUBBLE : Look.READ_ON_GRAY_BUBBLE;
        }
        return null;
    }

    /**
     * After upstream has drawn the ticks: restyles delivered and read ones, leaves the rest.
     * {@code onBubble} is the bubble's text colour.
     */
    public static void apply(
            final ImageView ticks,
            final int status,
            final boolean ownColourfulBubble,
            @ColorInt final int onBubble) {
        final Look look = look(status, ownColourfulBubble);
        if (look == null) {
            return;
        }
        final @ColorInt int color =
                switch (look) {
                    case DELIVERED -> ColorUtils.setAlphaComponent(onBubble, DELIVERED_ALPHA);
                    case READ_ON_OWN_BUBBLE ->
                            MaterialColors.getColor(ticks, R.attr.chatrixTickReadOnOwnBubble);
                    case READ_ON_GRAY_BUBBLE ->
                            MaterialColors.getColor(
                                    ticks, androidx.appcompat.R.attr.colorPrimary);
                };
        ticks.setImageResource(
                look == Look.DELIVERED
                        ? R.drawable.ic_done_all_24dp
                        : R.drawable.ic_done_all_bold_24dp);
        ImageViewCompat.setImageTintList(ticks, ColorStateList.valueOf(color));
    }
}
