package eu.siacs.conversations.ui.chatrix;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.Config;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Reaction;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chatrix.One: the reaction chips under a message take one row. What does not fit hides behind a
 * "+N" chip; tapping it shows all, and a fold chip puts them back in one row (user's pick
 * 2026-12-16, mockup option B). Your own reactions always stay in the row, so you can take them
 * back without opening it. Upstream (BindingAdapters.setReactions) builds the chips; this only
 * hides some and adds the two chips, after the row has been measured, before it is drawn.
 */
public final class ReactionRow {

    /** Opened rows (message uuids), newest last; UI thread only. Bounded: a long chat stays cheap. */
    private static final int MAX_OPEN = 200;

    private static final Set<String> OPEN = new LinkedHashSet<>();

    private ReactionRow() {}

    /**
     * Which reaction chips stay in a row of {@code avail} pixels. Every chip takes its width plus
     * {@code spacing}; {@code rest} is the room the "+N" chip (and the add chip, if shown) needs
     * after the last one. All fit without "+N": all shown. Otherwise your own first (skipping one
     * that does not fit), then the others in their order until one does not fit.
     */
    public static boolean[] fit(
            final int[] widths,
            final boolean[] ours,
            final int spacing,
            final int addWidth,
            final int plusWidth,
            final int avail) {
        final int n = widths.length;
        final boolean[] shown = new boolean[n];
        final int add = addWidth > 0 ? spacing + addWidth : 0;
        long all = add - spacing; // n chips have n - 1 gaps between them
        for (final int w : widths) {
            all += (long) w + spacing;
        }
        if (n == 0 || all <= avail) {
            java.util.Arrays.fill(shown, true);
            return shown;
        }
        long left = (long) avail - plusWidth - add;
        for (int i = 0; i < n; i++) {
            if (ours[i] && widths[i] + spacing <= left) {
                shown[i] = true;
                left -= widths[i] + spacing;
            }
        }
        for (int i = 0; i < n; i++) {
            if (ours[i]) {
                continue;
            }
            if (widths[i] + spacing > left) {
                break;
            }
            shown[i] = true;
            left -= widths[i] + spacing;
        }
        return shown;
    }

    /**
     * Called right after upstream filled {@code group}: one chip per reaction, in order, then the
     * add chip if there is one.
     */
    public static void apply(
            final ChipGroup group, final String uuid, final Reaction.Aggregated aggregated) {
        try {
            final List<Map.Entry<String, Integer>> reactions = aggregated.reactions;
            final int n = reactions == null ? 0 : reactions.size();
            final Object token = new Object();
            group.setTag(token); // a newer bind of this recycled row wins
            if (n == 0 || group.getVisibility() != View.VISIBLE || group.getChildCount() < n) {
                return;
            }
            if (OPEN.contains(uuid)) {
                showAll(group, uuid, aggregated, n);
                return;
            }
            group.getViewTreeObserver()
                    .addOnPreDrawListener(
                            new ViewTreeObserver.OnPreDrawListener() {
                                @Override
                                public boolean onPreDraw() {
                                    group.getViewTreeObserver().removeOnPreDrawListener(this);
                                    if (group.getTag() != token) {
                                        return true;
                                    }
                                    try {
                                        return !collapse(group, uuid, aggregated, n);
                                    } catch (final RuntimeException e) {
                                        // nothing stays hidden without a "+N" to open it
                                        for (int i = 0; i < group.getChildCount(); i++) {
                                            group.getChildAt(i).setVisibility(View.VISIBLE);
                                        }
                                        failed(e);
                                        return false;
                                    }
                                }
                            });
        } catch (final RuntimeException e) {
            failed(e);
        }
    }

    /** True if the row changed (the frame is then skipped and laid out again). */
    private static boolean collapse(
            final ChipGroup group,
            final String uuid,
            final Reaction.Aggregated aggregated,
            final int n) {
        final int avail = group.getWidth() - group.getPaddingLeft() - group.getPaddingRight();
        if (avail <= 0 || group.getChildCount() < n) {
            return false;
        }
        final boolean hasAdd = group.getChildCount() > n;
        final int[] widths = new int[n];
        final boolean[] ours = new boolean[n];
        for (int i = 0; i < n; i++) {
            widths[i] = group.getChildAt(i).getMeasuredWidth();
            ours[i] = aggregated.ourReactions.contains(aggregated.reactions.get(i).getKey());
        }
        final int addWidth = hasAdd ? group.getChildAt(n).getMeasuredWidth() : 0;
        final Chip plus = chip(group);
        plus.setText("+" + n); // widest it can be
        plus.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        final boolean[] shown =
                fit(
                        widths,
                        ours,
                        group.getChipSpacingHorizontal(),
                        addWidth,
                        plus.getMeasuredWidth(),
                        avail);
        int hidden = 0;
        for (int i = 0; i < n; i++) {
            if (!shown[i]) {
                group.getChildAt(i).setVisibility(View.GONE);
                hidden++;
            }
        }
        if (hidden == 0) {
            return false;
        }
        plus.setText("+" + hidden);
        plus.setContentDescription(group.getContext().getString(R.string.chatrix_reactions_show_all));
        plus.setOnClickListener(
                v -> {
                    OPEN.remove(uuid);
                    OPEN.add(uuid);
                    final Iterator<String> oldest = OPEN.iterator();
                    while (OPEN.size() > MAX_OPEN) {
                        oldest.next();
                        oldest.remove();
                    }
                    group.removeView(plus);
                    showAll(group, uuid, aggregated, n);
                });
        group.addView(plus, n);
        return true;
    }

    private static void showAll(
            final ChipGroup group,
            final String uuid,
            final Reaction.Aggregated aggregated,
            final int n) {
        for (int i = 0; i < n; i++) {
            group.getChildAt(i).setVisibility(View.VISIBLE);
        }
        final Chip fold = chip(group);
        fold.setChipIconResource(R.drawable.ic_chatrix_expand_less_24dp);
        fold.setChipIconTint(
                MaterialColors.getColorStateListOrNull(
                        group.getContext(), com.google.android.material.R.attr.colorOnSurface));
        fold.setTextStartPadding(0.0f);
        fold.setTextEndPadding(0.0f);
        fold.setContentDescription(
                group.getContext().getString(R.string.chatrix_reactions_show_fewer));
        fold.setOnClickListener(
                v -> {
                    OPEN.remove(uuid);
                    group.removeView(fold);
                    apply(group, uuid, aggregated);
                    group.requestLayout();
                });
        group.addView(fold, n);
    }

    /**
     * A chip that looks like upstream's reaction chips (same size and colour; 33 dp, no 48 dp
     * touch area, user's pick 2026-12-17: wider gaps would fit fewer chips). It has its layout
     * params from the start: a TextView measured without them throws on its next setText
     * (TextView.checkForRelayout), which hid chips without a "+N" in cx1.8 (A1).
     */
    private static Chip chip(final ChipGroup group) {
        final Chip chip = new Chip(group.getContext());
        chip.setLayoutParams(
                new ChipGroup.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        chip.setEnsureMinTouchTargetSize(false);
        chip.setChipStartPadding(0.0f);
        chip.setChipEndPadding(0.0f);
        chip.setChipBackgroundColor(
                MaterialColors.getColorStateListOrNull(
                        group.getContext(),
                        com.google.android.material.R.attr.colorSurfaceContainerLow));
        return chip;
    }

    private static void failed(final RuntimeException e) {
        if (BuildConfig.DEBUG) {
            throw e;
        }
        Log.w(Config.LOGTAG, "chatrix: reaction row failed, all chips shown", e);
    }
}
