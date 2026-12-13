package eu.siacs.conversations.ui.chatrix;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import eu.siacs.conversations.R;
import eu.siacs.conversations.xmpp.jingle.RtpEndUserState;

/**
 * Chatrix.One: the pulsing green ring around the caller's picture while an incoming call rings,
 * the same as the call screen on chatrix.one and in the ad video (site styles.css, hp-ring: a 2 px
 * ring 8 px outside the picture, scale 0.94 to 1.18, opacity 0.8 to 0, 1.3 s ease-out, repeating).
 *
 * <p>Drawn on the picture's parent overlay, so the upstream layout stays untouched. The activity
 * owns one instance: {@link #show} on every state update, {@link #pause} in onStop and {@link
 * #resume} in onStart, so nothing animates while the screen is not seen (state updates also
 * arrive while the activity is stopped). With the system's animations off the ring stands still.
 */
public final class CallRing {

    static final long PERIOD_MS = 1300;
    static final float SCALE_FROM = 0.94f;
    static final float SCALE_TO = 1.18f;
    static final float ALPHA_FROM = 0.8f;
    static final float GAP_DP = 8f;
    static final float STROKE_DP = 2f;

    /** The picture the ring belongs around, or null when no ring is wanted. */
    @Nullable private View target;

    @ColorInt private int color;
    private boolean animate;
    private boolean paused = true; // until onStart

    // What is on screen now; all null while nothing is drawn.
    @Nullable private ViewGroup host;
    @Nullable private Ring ring;
    @Nullable private ValueAnimator animator;

    /** Whether the call screen rings in this state: only while an incoming call rings. */
    public static boolean ringsIn(@Nullable final RtpEndUserState state) {
        return state == RtpEndUserState.INCOMING_CALL;
    }

    /** Ring around {@code avatar} when {@code on} and the picture is visible, otherwise none. */
    public void show(@NonNull final View avatar, final boolean on) {
        final Context context = avatar.getContext();
        show(
                avatar,
                on,
                ContextCompat.getColor(context, R.color.chatrix_logo),
                animationsOn(context));
    }

    /** Values passed in, for tests: unit tests cannot read app resources. */
    void show(
            @NonNull final View avatar,
            final boolean on,
            @ColorInt final int color,
            final boolean animate) {
        final View wanted =
                on
                                && avatar.getVisibility() == View.VISIBLE
                                && avatar.getParent() instanceof ViewGroup
                        ? avatar
                        : null;
        if (wanted == target && color == this.color && animate == this.animate) {
            return; // the same again (every state update): keep the pulse going, no jump
        }
        detach();
        this.target = wanted;
        this.color = color;
        this.animate = animate;
        if (!paused) {
            attach();
        }
    }

    /** onStop: no drawing and no animation while the screen is not seen. */
    public void pause() {
        paused = true;
        detach();
    }

    /** onStart: back as it was, if a ring is still wanted. */
    public void resume() {
        paused = false;
        attach();
    }

    boolean shown() {
        return ring != null;
    }

    boolean animating() {
        return animator != null && animator.isStarted();
    }

    private void attach() {
        if (target == null || ring != null || !(target.getParent() instanceof ViewGroup parent)) {
            return;
        }
        final Ring ring =
                new Ring(target, color, target.getResources().getDisplayMetrics().density);
        parent.getOverlay().add(ring);
        target.addOnLayoutChangeListener(ring);
        ring.place();
        this.host = parent;
        this.ring = ring;
        if (animate) {
            final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(PERIOD_MS);
            animator.setInterpolator(new LinearInterpolator()); // the curve is in easeOut()
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.addUpdateListener(a -> ring.at(a.getAnimatedFraction()));
            animator.start();
            this.animator = animator;
        } else {
            ring.still();
        }
    }

    private void detach() {
        if (animator != null) {
            animator.removeAllUpdateListeners();
            animator.cancel();
            animator = null;
        }
        if (ring != null && host != null) {
            host.getOverlay().remove(ring);
            ring.avatar.removeOnLayoutChangeListener(ring);
        }
        ring = null;
        host = null;
    }

    /** False when the user (or battery saver) set the animator duration scale to 0. */
    static boolean animationsOn(@NonNull final Context context) {
        return Settings.Global.getFloat(
                        context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                != 0f;
    }

    /** Ring size at {@code fraction} of one pulse: 0.94 at the start, 1.18 at the end. */
    static float scaleAt(final float fraction) {
        return SCALE_FROM + (SCALE_TO - SCALE_FROM) * easeOut(fraction);
    }

    /** Ring opacity at {@code fraction} of one pulse: 0.8 at the start, 0 at the end. */
    static float alphaAt(final float fraction) {
        return ALPHA_FROM * (1f - easeOut(fraction));
    }

    /**
     * CSS ease-out, cubic-bezier(0, 0, 0.58, 1): progress at time {@code x}. Solved by a fixed
     * number of halvings (x(t) rises steadily), so any input ends quickly; outside 0..1 and NaN
     * are clamped.
     */
    static float easeOut(final float x) {
        if (!(x > 0f)) {
            return 0f;
        }
        if (x >= 1f) {
            return 1f;
        }
        float lo = 0f;
        float hi = 1f;
        for (int i = 0; i < 24; i++) {
            final float t = (lo + hi) / 2f;
            if (bezier(t, 0f, 0.58f) < x) {
                lo = t;
            } else {
                hi = t;
            }
        }
        return bezier((lo + hi) / 2f, 0f, 1f);
    }

    /** One coordinate of a cubic bezier from 0 to 1 with the control values p1 and p2. */
    private static float bezier(final float t, final float p1, final float p2) {
        final float u = 1f - t;
        return 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t;
    }

    /** The ring, drawn around the avatar in its parent's coordinates. */
    private static final class Ring extends Drawable implements View.OnLayoutChangeListener {

        private final View avatar;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float gap;
        private final float stroke;
        private float scale = SCALE_FROM;
        private float opacity = ALPHA_FROM;
        private float cx;
        private float cy;

        Ring(final View avatar, @ColorInt final int color, final float density) {
            this.avatar = avatar;
            this.gap = GAP_DP * density;
            this.stroke = STROKE_DP * density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color);
        }

        void at(final float fraction) {
            scale = scaleAt(fraction);
            opacity = alphaAt(fraction);
            invalidateSelf();
        }

        void still() {
            scale = 1f;
            opacity = ALPHA_FROM;
            invalidateSelf();
        }

        /** Bounds = the biggest the ring gets, so a redraw covers every frame of the pulse. */
        void place() {
            final int w = avatar.getWidth();
            if (w <= 0) {
                setBounds(0, 0, 0, 0);
                return;
            }
            cx = avatar.getX() + w / 2f;
            cy = avatar.getY() + avatar.getHeight() / 2f;
            final int r = (int) Math.ceil((w / 2f + gap) * SCALE_TO) + 1;
            final int x = Math.round(cx);
            final int y = Math.round(cy);
            setBounds(x - r, y - r, x + r, y + r);
            invalidateSelf();
        }

        @Override
        public void onLayoutChange(
                final View v,
                final int left,
                final int top,
                final int right,
                final int bottom,
                final int oldLeft,
                final int oldTop,
                final int oldRight,
                final int oldBottom) {
            place();
        }

        @Override
        public void draw(@NonNull final Canvas canvas) {
            final int w = avatar.getWidth();
            if (w <= 0 || getBounds().isEmpty()) {
                return;
            }
            // As the site: the ring's outer edge is gap outside the picture, and scale grows
            // the whole ring, its width too.
            final float width = stroke * scale;
            final float outer = (w / 2f + gap) * scale;
            paint.setStrokeWidth(width);
            paint.setAlpha(Math.round(255f * opacity));
            canvas.drawCircle(cx, cy, outer - width / 2f, paint);
        }

        @Override
        public void setAlpha(final int alpha) {}

        @Override
        public void setColorFilter(@Nullable final ColorFilter colorFilter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
