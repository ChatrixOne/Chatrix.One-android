package eu.siacs.conversations.ui.chatrix;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;

/**
 * Chatrix.One, cx1.8 bug A1 (accessibility check 2026-12-16): the "+N" chip was measured, then
 * got its final text before it had layout params; Android's TextView then throws, and the row
 * kept chips hidden with no "+N" to open them. Chips cannot be built in these tests (no app or
 * Material resources), so this proves the Android behaviour the fix relies on, and the source
 * checks keep the fix in place.
 */
@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ReactionRowViewTest {

    private static final String SOURCE =
            "src/main/java/eu/siacs/conversations/ui/chatrix/ReactionRow.java";

    private static TextView measured(final boolean withParams) {
        final TextView view = new TextView(RuntimeEnvironment.getApplication());
        if (withParams) {
            view.setLayoutParams(
                    new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        view.setText("+8");
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        return view;
    }

    @Test
    public void measuredTextWithoutParamsThrowsOnNewText() {
        final TextView view = measured(false);
        Assert.assertThrows(NullPointerException.class, () -> view.setText("+3"));
    }

    @Test
    public void measuredTextWithParamsTakesNewText() {
        final TextView view = measured(true);
        view.setText("+3");
        Assert.assertEquals("+3", view.getText().toString());
    }

    @Test
    public void everyChipWeMakeHasParamsFromTheStart() throws IOException {
        final String source = read();
        final int start = source.indexOf("private static Chip chip(");
        final int end = source.indexOf("return chip;", start);
        Assert.assertTrue("chip() not found", start > 0 && end > start);
        final String body = source.substring(start, end);
        Assert.assertTrue(
                "chip() must set layout params", body.contains("chip.setLayoutParams("));
        // only chip() makes chips: no other "new Chip(" that could miss them
        Assert.assertEquals(source.indexOf("new Chip("), source.lastIndexOf("new Chip("));
    }

    @Test
    public void aFailureShowsEveryChip() throws IOException {
        final String source = read();
        final int caught = source.indexOf("} catch (final RuntimeException e) {");
        final int failed = source.indexOf("failed(e);", caught);
        Assert.assertTrue(caught > 0 && failed > caught);
        Assert.assertTrue(
                "the catch after collapse() must make the chips visible again",
                source.substring(caught, failed).contains("setVisibility(View.VISIBLE)"));
    }

    @Test
    public void ourChipsMatchUpstreamSize() throws IOException {
        // "+N" and fold sit between upstream's chips: the same 33 dp, no 48 dp touch area
        // (user's pick 2026-12-17; 48 dp widened the gaps so fewer chips fit in the row)
        final String source = read();
        Assert.assertTrue(source.contains("chip.setEnsureMinTouchTargetSize(false);"));
        Assert.assertFalse(source.contains("setEnsureMinTouchTargetSize(true)"));
    }

    private static String read() throws IOException {
        return new String(Files.readAllBytes(Paths.get(SOURCE)), StandardCharsets.UTF_8);
    }
}
