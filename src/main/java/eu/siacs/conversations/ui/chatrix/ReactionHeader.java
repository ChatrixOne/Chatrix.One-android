package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.color.MaterialColors;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Message;
import java.util.Collection;
import java.util.Set;
import java.util.function.Consumer;

/** Chatrix.One: row of quick reaction emojis shown as header of the message context menu. */
public final class ReactionHeader {

    /** The visible circle; cells sit side by side, so the row is as wide as before (cx1.8). */
    static final int CIRCLE_DP = 38;

    static final int CELL_WIDTH_DP = CIRCLE_DP + 2;

    /** 48 dp tall touch area (accessibility check 2026-12-16, A4); the circle stays 38 dp. */
    static final int CELL_HEIGHT_DP = 48;

    static final int EMOJI_SP = 22;

    /**
     * Emojis grow with the system font size up to this, so they stay inside their circle and do
     * not touch at the largest font (A4); seven of them must still fit in the menu's width.
     */
    static final int EMOJI_MAX_DP = 26;

    private ReactionHeader() {}

    /** Emoji size in px: the user's font size, but never bigger than {@link #EMOJI_MAX_DP}. */
    static float emojiPx(final float scaledPx, final float density) {
        return Math.min(scaledPx, EMOJI_MAX_DP * density);
    }

    public static View create(
            final Context context,
            final Message message,
            final Consumer<String> onEmoji,
            final Runnable onMore,
            final Runnable onKeyboard) {
        final float density = context.getResources().getDisplayMetrics().density;
        final int accent =
                MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xff00a87a);
        final Set<String> ours = message.getAggregatedReactions().ourReactions;
        // a group may allow only some emojis: offer those, as upstream's AddReactionDialog does
        final Collection<String> allowed = QuickActions.allowedEmojis(message);

        final LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(
                (int) (12 * density), (int) (9 * density), (int) (12 * density), (int) (2 * density));
        // top 9 dp + the cell's 5 dp above the circle = the 14 dp the circles had before

        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        header.addView(
                row,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));

        for (final String emoji : QuickActions.rowEmojis(allowed)) {
            final TextView tv = new TextView(context);
            tv.setText(emoji);
            // applyDimension follows Android 14's non-linear font scaling
            tv.setTextSize(
                    TypedValue.COMPLEX_UNIT_PX,
                    emojiPx(
                            TypedValue.applyDimension(
                                    TypedValue.COMPLEX_UNIT_SP,
                                    EMOJI_SP,
                                    context.getResources().getDisplayMetrics()),
                            density));
            tv.setGravity(Gravity.CENTER);
            tv.setContentDescription(emoji);
            final int insetX = Math.round((CELL_WIDTH_DP - CIRCLE_DP) / 2f * density);
            final int insetY = Math.round((CELL_HEIGHT_DP - CIRCLE_DP) / 2f * density);
            tv.setBackground(
                    new InsetDrawable(
                            circle(accent, ours.contains(emoji)), insetX, insetY, insetX, insetY));
            tv.setOnClickListener(
                    v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                        onEmoji.accept(emoji);
                    });
            row.addView(tv, cell(density));
        }

        // second line: same "more" + "keyboard" buttons as the Add reaction dialog
        if (QuickActions.closedChoice(allowed)) {
            return header;
        }
        final View actions =
                LayoutInflater.from(context).inflate(R.layout.chatrix_reaction_actions, header, false);
        actions.findViewById(R.id.chatrix_more_reactions).setOnClickListener(v -> onMore.run());
        actions.findViewById(R.id.chatrix_keyboard_reaction)
                .setOnClickListener(v -> onKeyboard.run());
        header.addView(actions);
        return header;
    }

    private static LinearLayout.LayoutParams cell(final float density) {
        // fixed size cells packed in the centre instead of stretched across the dialog
        return new LinearLayout.LayoutParams(
                Math.round(CELL_WIDTH_DP * density), Math.round(CELL_HEIGHT_DP * density));
    }

    private static RippleDrawable circle(final int accent, final boolean selected) {
        final GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        // accent-soft from the website: accent at 14% opacity
        shape.setColor(selected ? (accent & 0x00ffffff) | 0x30000000 : 0x00000000);
        final GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xff000000);
        return new RippleDrawable(
                ColorStateList.valueOf((accent & 0x00ffffff) | 0x40000000), shape, mask);
    }
}
