package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import eu.siacs.conversations.xmpp.jingle.RtpEndUserState;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Random;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;

/**
 * Chatrix.One: the green ring pulses around the caller's picture only while an incoming call
 * rings and only while the call screen is seen (an animation left running wakes the phone for
 * nothing), with the same curve as the site's call screen.
 */
@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CallRingTest {

    private static final int GREEN = 0xff00c896;
    private static final float EPS = 1e-4f;

    private View avatar;
    private CallRing ring;

    @Before
    public void setUp() {
        final Context context = RuntimeEnvironment.getApplication();
        final FrameLayout parent = new FrameLayout(context);
        avatar = new View(context);
        parent.addView(avatar, new FrameLayout.LayoutParams(192, 192));
        parent.measure(
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, 400, 400);
        ring = new CallRing();
        ring.resume(); // as after onStart
    }

    @Test
    public void ringsOnlyWhileAnIncomingCallRings() {
        for (final RtpEndUserState state : RtpEndUserState.values()) {
            Assert.assertEquals(
                    state.name(), state == RtpEndUserState.INCOMING_CALL, CallRing.ringsIn(state));
        }
        Assert.assertFalse(CallRing.ringsIn(null));
    }

    @Test
    public void ringingStartsThePulseAndAcceptingStopsIt() {
        ring.show(avatar, CallRing.ringsIn(RtpEndUserState.INCOMING_CALL), GREEN, true);
        Assert.assertTrue(ring.shown());
        Assert.assertTrue(ring.animating());

        ring.show(avatar, CallRing.ringsIn(RtpEndUserState.ACCEPTING_CALL), GREEN, true);
        Assert.assertFalse(ring.shown());
        Assert.assertFalse(ring.animating());
    }

    @Test
    public void theSameStateAgainKeepsThePulseRunning() {
        ring.show(avatar, true, GREEN, true);
        Assert.assertTrue(ring.animating());
        ring.show(avatar, true, GREEN, true); // every state update calls show again
        Assert.assertTrue(ring.shown());
        Assert.assertTrue(ring.animating());
    }

    @Test
    public void nothingRunsWhileTheScreenIsStopped() {
        ring.show(avatar, true, GREEN, true);
        ring.pause(); // onStop
        Assert.assertFalse(ring.shown());
        Assert.assertFalse(ring.animating());

        ring.show(avatar, true, GREEN, true); // a state update while stopped
        Assert.assertFalse(ring.animating());

        ring.resume(); // onStart, the call still rings
        Assert.assertTrue(ring.shown());
        Assert.assertTrue(ring.animating());
    }

    @Test
    public void callEndedWhileStoppedShowsNothingOnReturn() {
        ring.show(avatar, true, GREEN, true);
        ring.pause();
        ring.show(avatar, false, GREEN, true);
        ring.resume();
        Assert.assertFalse(ring.shown());
        Assert.assertFalse(ring.animating());
    }

    @Test
    public void startsOnlyAfterTheFirstOnStart() {
        final CallRing fresh = new CallRing();
        fresh.show(avatar, true, GREEN, true);
        Assert.assertFalse(fresh.animating());
        fresh.resume();
        Assert.assertTrue(fresh.animating());
        fresh.pause();
    }

    @Test
    public void animationsOffGiveAStillRing() {
        ring.show(avatar, true, GREEN, false);
        Assert.assertTrue(ring.shown());
        Assert.assertFalse(ring.animating());
    }

    @Test
    public void noRingAroundAHiddenOrLoosePicture() {
        avatar.setVisibility(View.GONE); // landscape: upstream hides the picture
        ring.show(avatar, true, GREEN, true);
        Assert.assertFalse(ring.shown());

        final View loose = new View(RuntimeEnvironment.getApplication()); // no parent
        ring.show(loose, true, GREEN, true);
        Assert.assertFalse(ring.shown());
        Assert.assertFalse(ring.animating());
    }

    @Test
    public void easeOutMatchesTheCssCurve() {
        // cubic-bezier(0, 0, 0.58, 1), reference values solved separately with Newton's method
        final float[][] ref = {
            {0.1f, 0.16057f},
            {0.25f, 0.37814f},
            {0.5f, 0.68464f},
            {0.75f, 0.90654f},
            {0.9f, 0.98297f}
        };
        for (final float[] r : ref) {
            Assert.assertEquals("x=" + r[0], r[1], CallRing.easeOut(r[0]), 2e-4f);
        }
    }

    @Test
    public void easeOutStaysInRangeAndOnlyRises() {
        Assert.assertEquals(0f, CallRing.easeOut(Float.NaN), 0f);
        Assert.assertEquals(0f, CallRing.easeOut(-5f), 0f);
        Assert.assertEquals(1f, CallRing.easeOut(7f), 0f);
        Assert.assertEquals(1f, CallRing.easeOut(Float.POSITIVE_INFINITY), 0f);
        float last = 0f;
        for (int i = 0; i <= 1000; i++) {
            final float y = CallRing.easeOut(i / 1000f);
            Assert.assertTrue("step " + i, y >= last && y <= 1f);
            last = y;
        }
        final Random random = new Random(1300);
        for (int i = 0; i < 10_000; i++) {
            final float y = CallRing.easeOut(random.nextFloat() * 3f - 1f);
            Assert.assertTrue(y >= 0f && y <= 1f);
        }
    }

    @Test
    public void pulseRunsFromSmallAndBrightToBigAndGoneAsOnTheSite() {
        Assert.assertEquals(0.94f, CallRing.scaleAt(0f), EPS);
        Assert.assertEquals(0.8f, CallRing.alphaAt(0f), EPS);
        Assert.assertEquals(1.18f, CallRing.scaleAt(1f), EPS);
        Assert.assertEquals(0f, CallRing.alphaAt(1f), EPS);
        // half way in time the ring is already 68% of the way out (ease-out), size and fade alike
        Assert.assertEquals(0.94f + 0.24f * 0.68464f, CallRing.scaleAt(0.5f), 2e-4f);
        Assert.assertEquals(0.8f * (1f - 0.68464f), CallRing.alphaAt(0.5f), 2e-4f);
        Assert.assertEquals(1300, CallRing.PERIOD_MS);
    }

    /** Source guard: the hooks that keep the ring tied to the screen's life stay in place. */
    @Test
    public void callScreenPausesAndResumesTheRing() throws IOException {
        final Path file =
                Paths.get("src/main/java/eu/siacs/conversations/ui/RtpSessionActivity.java");
        final String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        Assert.assertTrue(body(source, "public void onStart()").contains("callRing.resume();"));
        Assert.assertTrue(body(source, "public void onStop()").contains("callRing.pause();"));
        Assert.assertTrue(
                body(
                                source,
                                "private void updateIncomingCallScreen(final RtpEndUserState state,"
                                        + " final Contact contact)")
                        .contains("callRing.show(binding.contactPhoto, CallRing.ringsIn(state));"));
    }

    private static String body(final String source, final String signature) {
        final int start = source.indexOf(signature);
        Assert.assertTrue("missing " + signature, start >= 0);
        final int end = source.indexOf("\n    }\n", start);
        Assert.assertTrue(end > start);
        return source.substring(start, end);
    }
}
