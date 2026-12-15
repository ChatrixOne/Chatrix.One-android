package eu.siacs.conversations.xmpp.manager;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Assert;
import org.junit.Test;

/**
 * Audit 2026-12-15, S6-3: our code inside upstream's reaction handling must never stop a reaction
 * from being stored, nor crash the app in release builds. Unit tests run the debug variant (where
 * the error is rethrown on purpose), so the structure is checked in the source.
 */
public class ReactionHookGuardTest {

    private static String source() throws IOException {
        return new String(
                Files.readAllBytes(
                        new File(
                                        "src/main/java/eu/siacs/conversations/xmpp/manager/ReactionManager.java")
                                .toPath()),
                StandardCharsets.UTF_8);
    }

    private static String method(final String source, final String start) {
        final int from = source.indexOf(start);
        Assert.assertTrue("missing: " + start, from >= 0);
        final int end = source.indexOf("\n    }\n", from);
        return source.substring(from, end);
    }

    @Test
    public void previousReactionsAreReadSafely() throws IOException {
        final String source = source();
        Assert.assertEquals(
                "both branches use the guarded helper",
                2,
                source.split("final var previous =\\s+chatrixPrevious\\(", -1).length - 1);
        final String helper = method(source, "private static Collection<String> chatrixPrevious(");
        Assert.assertTrue(helper.contains("try {"));
        Assert.assertTrue(helper.contains("catch (final RuntimeException e)"));
        Assert.assertTrue("an empty set on failure", helper.contains("return ImmutableSet.of();"));
        Assert.assertTrue("no unguarded sender lookup", source.contains("r.from != null && fromBare"));
    }

    @Test
    public void theNotificationIsGuarded() throws IOException {
        final String notify = method(source(), "private void chatrixNotify(");
        final int tryAt = notify.indexOf("try {");
        final int push = notify.indexOf("pushReaction(");
        final int catchAt = notify.indexOf("catch (final RuntimeException e)");
        Assert.assertTrue("pushReaction inside try/catch", tryAt >= 0 && tryAt < push && push < catchAt);
        Assert.assertTrue(notify.contains("chatrixFailed(\"reaction notification\", e);"));
    }

    @Test
    public void onlyDebugBuildsCrash() throws IOException {
        final String failed = method(source(), "private static void chatrixFailed(");
        final int debug = failed.indexOf("if (BuildConfig.DEBUG) {");
        final int rethrow = failed.indexOf("throw e;");
        final int log = failed.indexOf("Log.w(");
        Assert.assertTrue("rethrow only under BuildConfig.DEBUG", debug >= 0 && rethrow > debug);
        Assert.assertTrue("release builds log", log > rethrow);
        Assert.assertEquals("one throw", 1, failed.split("throw ", -1).length - 1);
    }
}
