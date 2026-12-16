package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;

/** Phone test 2026-12-16, S3a-2: a double-tap on a link opened it and copied the message. */
@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TapTargetsTest {

    private static final Context CONTEXT = RuntimeEnvironment.getApplication();

    private static FrameLayout row() {
        final FrameLayout row = new FrameLayout(CONTEXT);
        row.layout(0, 0, 400, 200);
        return row;
    }

    private static View child(final FrameLayout parent, int l, int t, int r, int b) {
        final View view = new View(CONTEXT);
        parent.addView(view);
        view.layout(l, t, r, b);
        return view;
    }

    @Test
    public void viewsThatOpenSomething() {
        final FrameLayout row = row();
        final View button = child(row, 10, 10, 110, 110);
        button.setOnClickListener(v -> {});
        Assert.assertTrue("on the button", TapTargets.handlesTap(row, 50, 50));
        Assert.assertFalse("beside it", TapTargets.handlesTap(row, 200, 150));
        button.setEnabled(false);
        Assert.assertFalse("disabled", TapTargets.handlesTap(row, 50, 50));
        button.setEnabled(true);
        button.setVisibility(View.GONE);
        Assert.assertFalse("hidden", TapTargets.handlesTap(row, 50, 50));
    }

    @Test
    public void plainPartsOfTheRowStillDoubleTap() {
        final FrameLayout row = row();
        row.setOnClickListener(v -> {});
        child(row, 10, 10, 110, 110).setOnClickListener(null); // clickable, but no listener
        Assert.assertFalse(TapTargets.handlesTap(row, 50, 50));
        Assert.assertFalse("the row's own listener does not count", TapTargets.handlesTap(row, 300, 150));
    }

    @Test
    public void nestedViewsUseTheirOwnPosition() {
        final FrameLayout row = row();
        final FrameLayout bubble = new FrameLayout(CONTEXT);
        row.addView(bubble);
        bubble.layout(200, 100, 400, 200);
        child(bubble, 0, 0, 50, 50).setOnClickListener(v -> {}); // at 200..250, 100..150 in the row
        Assert.assertTrue(TapTargets.handlesTap(row, 220, 120));
        Assert.assertFalse("same numbers, but in the row", TapTargets.handlesTap(row, 20, 20));
    }

    @Test
    public void linksInText() {
        final FrameLayout row = row();
        final TextView text = new TextView(CONTEXT);
        final SpannableString link = new SpannableString("LINK");
        link.setSpan(
                new ClickableSpan() {
                    @Override
                    public void onClick(final View widget) {}
                },
                0,
                link.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setText(link);
        row.addView(text);
        text.measure(
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        text.layout(0, 0, 400, 200);
        Assert.assertNotNull("laid out", text.getLayout());
        Assert.assertTrue("on the link", TapTargets.handlesTap(row, 1, 1));
        Assert.assertFalse("far beside the text", TapTargets.handlesTap(row, 399, 1));
        text.setText("LINK");
        text.measure(
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        text.layout(0, 0, 400, 200);
        Assert.assertFalse("plain text", TapTargets.handlesTap(row, 1, 1));
    }

    @Test
    public void theDoubleTapAsksFirst() throws IOException {
        final String source =
                new String(
                        Files.readAllBytes(
                                new File("src/main/java/eu/siacs/conversations/ui/widget/MessageListView.java")
                                        .toPath()),
                        StandardCharsets.UTF_8);
        final int check = source.indexOf("TapTargets.handlesTap(");
        final int action = source.indexOf("listener.onDoubleTap(position)");
        Assert.assertTrue("checked before the double-tap action", check >= 0 && check < action);
    }
}
