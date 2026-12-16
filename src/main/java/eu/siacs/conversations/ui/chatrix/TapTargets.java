package eu.siacs.conversations.ui.chatrix;

import android.text.Layout;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Chatrix.One: whether a tap in a message row lands on something that acts on a single tap: a link
 * in the text, or a view with a click listener (picture, download or play button, link preview
 * card). Our double-tap gesture only watches the taps, so the first tap of a double-tap has already
 * opened that thing; the double-tap action (e.g. copy) must not run on top of it (phone test
 * 2026-12-16, S3a-2: a double-tap on a link opened it and copied the message).
 */
public final class TapTargets {

    private TapTargets() {}

    /** x and y are relative to the row; the row's own click listener does not count. */
    public static boolean handlesTap(final View row, final float x, final float y) {
        return row instanceof ViewGroup group && inChildren(group, x, y);
    }

    private static boolean inChildren(final ViewGroup group, final float x, final float y) {
        // last drawn child first: it is the one on top
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            final View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            final float cx = x + group.getScrollX() - child.getLeft();
            final float cy = y + group.getScrollY() - child.getTop();
            if (cx < 0 || cy < 0 || cx >= child.getWidth() || cy >= child.getHeight()) {
                continue;
            }
            if (handles(child, cx, cy)) {
                return true;
            }
        }
        return false;
    }

    private static boolean handles(final View view, final float x, final float y) {
        if (view.isEnabled() && view.hasOnClickListeners()) {
            return true;
        }
        if (view instanceof TextView text && onLink(text, x, y)) {
            return true;
        }
        return view instanceof ViewGroup group && inChildren(group, x, y);
    }

    /** Same hit test as a link movement method: the character under the finger has a link. */
    static boolean onLink(final TextView view, final float x, final float y) {
        final Layout layout = view.getLayout();
        if (layout == null || !(view.getText() instanceof Spanned spanned)) {
            return false;
        }
        final int lx = (int) x - view.getTotalPaddingLeft() + view.getScrollX();
        final int ly = (int) y - view.getTotalPaddingTop() + view.getScrollY();
        if (ly < 0 || ly > layout.getHeight()) {
            return false;
        }
        final int line = layout.getLineForVertical(ly);
        if (lx < layout.getLineLeft(line) || lx > layout.getLineRight(line)) {
            return false; // beside the text of that line
        }
        final int offset = layout.getOffsetForHorizontal(line, lx);
        return spanned.getSpans(offset, offset, ClickableSpan.class).length > 0;
    }
}
