package eu.siacs.conversations.ui.chatrix;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

/**
 * Audit 2026-12-15, S3c-1: an .onion account goes through Tor even with "Connect via Tor" off;
 * link previews and the update check must not then go out directly.
 */
public class TorUseTest {

    @Test
    public void onionServers() {
        Assert.assertTrue(TorUse.isOnion("abcdefghij234567.onion"));
        Assert.assertTrue("upper case", TorUse.isOnion("ABC.ONION"));
        Assert.assertTrue("trailing dot", TorUse.isOnion("abc.onion."));
        Assert.assertTrue("spaces", TorUse.isOnion(" abc.onion "));
        Assert.assertFalse(TorUse.isOnion("chatrix.one"));
        Assert.assertFalse("look-alike", TorUse.isOnion("x.onion.example.com"));
        Assert.assertFalse("no dot", TorUse.isOnion("notonion.com"));
        Assert.assertFalse("bare word", TorUse.isOnion("onion"));
        Assert.assertFalse(TorUse.isOnion(""));
        Assert.assertFalse(TorUse.isOnion(null));
    }

    @Test
    public void torInUse() {
        Assert.assertTrue("setting on", TorUse.inUse(true, List.of()));
        Assert.assertTrue("onion account", TorUse.inUse(false, List.of("chatrix.one", "abc.onion")));
        Assert.assertFalse("neither", TorUse.inUse(false, List.of("chatrix.one", "chatrix.eu")));
        Assert.assertFalse("no accounts", TorUse.inUse(false, List.of()));
    }

    @Test
    public void ourRequestsAskTorUse() throws IOException {
        final String previews = read("LinkPreviews.java");
        final int check = previews.indexOf("!TorUse.inUse(context)");
        final int fetch = previews.indexOf("fetchAndStore(cacheDir, url, generation)", check);
        Assert.assertTrue("link previews fetch only without Tor", check >= 0 && fetch > check);
        Assert.assertTrue("in the same condition", fetch - check < 200);

        final String update = read("UpdateCheckWorker.java");
        Assert.assertTrue("update check asks TorUse", update.contains("TorUse.inUse(context)"));
        Assert.assertFalse("not only the setting", update.contains("isUseTor()"));
    }

    private static String read(final String file) throws IOException {
        return new String(
                Files.readAllBytes(
                        new File("src/main/java/eu/siacs/conversations/ui/chatrix/" + file)
                                .toPath()),
                StandardCharsets.UTF_8);
    }
}
