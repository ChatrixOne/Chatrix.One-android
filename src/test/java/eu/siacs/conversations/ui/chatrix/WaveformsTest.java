package eu.siacs.conversations.ui.chatrix;

import android.os.Build;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.annotation.ConscryptMode;

/**
 * Chatrix.One: only a waveform of the whole file is cached for good (ultrareview 2026-11-26: one
 * cut short by the time limit was cached, and a long voice message looked silent at the end).
 * Decoding itself needs Android's media decoder and is not run here.
 */
@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class WaveformsTest {

    @Test
    public void theDecoderReportedTheEnd() {
        Assert.assertTrue(Waveforms.finished(true, true, false));
        Assert.assertTrue("passed the declared duration", Waveforms.finished(true, false, false));
    }

    @Test
    public void quietAfterTheLastInputIsTheEnd() {
        // some decoders never send the end flag: the idle limit ends the loop
        Assert.assertTrue(Waveforms.finished(false, true, false));
    }

    @Test
    public void cutShortIsNotFinished() {
        Assert.assertFalse("time limit", Waveforms.finished(false, true, true));
        Assert.assertFalse("time limit before all input", Waveforms.finished(false, false, true));
        Assert.assertFalse("stalled before all input", Waveforms.finished(false, false, false));
    }

    /** The disk cache is written only for a finished waveform. */
    @Test
    public void onlyAFinishedWaveformIsCached() throws IOException {
        final File file =
                new File(
                        System.getProperty("user.dir"),
                        "src/main/java/eu/siacs/conversations/ui/chatrix/Waveforms.java");
        Assert.assertTrue("source not found at " + file, file.isFile());
        final String source = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        final int write = source.indexOf("writeDiskCache(cacheDir, key, levels)");
        Assert.assertTrue("disk cache write not found", write >= 0);
        Assert.assertEquals(
                "one write only", write, source.lastIndexOf("writeDiskCache(cacheDir, key, levels)"));
        final int guard = source.lastIndexOf("if (decoded.finished())", write);
        Assert.assertTrue("write not guarded by finished()", guard >= 0 && write - guard < 120);
        Assert.assertTrue(
                "decode reports finished()",
                source.contains("return new Decoded(peaks, finished(outputDone, inputDone, outOfTime))"));
    }

    // --- a file that cannot be decoded is decoded once per app run (ultrareview 2026-11-27) ---

    @Test
    public void failuresAreRememberedUpToTheLimit() {
        final Waveforms.Failures failures = new Waveforms.Failures(3);
        Assert.assertFalse(failures.contains("a"));
        failures.add("a");
        failures.add("b");
        failures.add("c");
        Assert.assertTrue(failures.contains("a")); // looked at now: kept longer than b
        failures.add("d");
        Assert.assertEquals(3, failures.size());
        Assert.assertFalse("looked at longest ago goes first", failures.contains("b"));
        Assert.assertTrue(failures.contains("a"));
        Assert.assertTrue(failures.contains("d"));
        for (int i = 0; i < 10_000; ++i) {
            failures.add("x" + i);
        }
        Assert.assertEquals(3, failures.size());
    }

    @Test
    public void aFailedFileIsDecodedOnlyOnce() throws IOException {
        final File dir = Files.createTempDirectory("wf").toFile();
        final File audio = new File(dir, "bad.opus");
        Files.write(audio.toPath(), new byte[] {1, 2, 3});
        final AtomicInteger calls = new AtomicInteger();
        final Waveforms.Decoder failing =
                f -> {
                    calls.incrementAndGet();
                    return null;
                };
        final File cache = new File(dir, "cache");
        for (int i = 0; i < 5; ++i) {
            Assert.assertNull(Waveforms.load(audio, Waveforms.key(audio), cache, failing));
        }
        Assert.assertEquals(1, calls.get());
        // the same path with other content (a finished download, a new file) gets a new try
        Files.write(audio.toPath(), new byte[] {1, 2, 3, 4, 5});
        Assert.assertNull(Waveforms.load(audio, Waveforms.key(audio), cache, failing));
        Assert.assertEquals(2, calls.get());
    }

    @Test
    public void aMissingFileIsNoFailure() throws IOException {
        final File dir = Files.createTempDirectory("wf").toFile();
        final File audio = new File(dir, "later.opus");
        final String key = Waveforms.key(audio);
        final AtomicInteger calls = new AtomicInteger();
        final Waveforms.Decoder decoder =
                f -> {
                    calls.incrementAndGet();
                    return new Waveforms.Decoded(new float[] {0.5f}, false);
                };
        final File cache = new File(dir, "cache");
        Assert.assertNull(Waveforms.load(audio, key, cache, decoder));
        Assert.assertEquals("nothing to decode yet", 0, calls.get());
        Files.write(audio.toPath(), new byte[] {1});
        // same key on purpose: only a remembered failure could stop this
        Assert.assertNotNull(Waveforms.load(audio, key, cache, decoder));
        Assert.assertEquals(1, calls.get());
        Assert.assertNotNull("kept in memory", Waveforms.load(audio, key, cache, decoder));
        Assert.assertEquals(1, calls.get());
    }

    @Test
    public void rememberedFailuresSkipTheBackgroundThread() throws IOException {
        final String source =
                new String(
                        Files.readAllBytes(
                                new File(
                                                System.getProperty("user.dir"),
                                                "src/main/java/eu/siacs/conversations/ui/chatrix/Waveforms.java")
                                        .toPath()),
                        StandardCharsets.UTF_8);
        final int get = source.indexOf("public static void get(");
        final int check = source.indexOf("if (FAILED.contains(key)) {", get);
        final int background = source.indexOf("final float[] result = load(", get);
        Assert.assertTrue("get() answers a known failure at once", get >= 0 && check > get);
        Assert.assertTrue("before the background thread", background > check);
        Assert.assertTrue(source.contains("FAILED.add(key);"));
    }

    // Audit 2026-12-15, S6-2: a received WAV with 0 channels crashed Android 6 natively
    // inside MediaExtractor. Below Android 7 nothing is decoded (flat bars).
    @Test
    public void noWaveformsBeforeAndroid7() {
        Assert.assertFalse("Android 6", Waveforms.decodes(Build.VERSION_CODES.M));
        Assert.assertTrue("Android 7", Waveforms.decodes(Build.VERSION_CODES.N));
        Assert.assertTrue("Android 17", Waveforms.decodes(37));
    }

    @Test
    public void android6AnswersAtOnceWithoutDecoding() throws IOException {
        // Robolectric 4.18 has no Android 6 runtime: pretend the version for this test only
        final int realSdk = Build.VERSION.SDK_INT;
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", Build.VERSION_CODES.M);
        try {
            android6Check();
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", realSdk);
        }
    }

    private static void android6Check() throws IOException {
        final File audio = File.createTempFile("voice", ".wav");
        Files.write(audio.toPath(), "RIFF....WAVEfmt hostile".getBytes(StandardCharsets.US_ASCII));
        final AtomicInteger calls = new AtomicInteger();
        final float[][] result = {{1f}};
        Waveforms.get(
                RuntimeEnvironment.getApplication(),
                audio,
                levels -> {
                    calls.incrementAndGet();
                    result[0] = levels;
                });
        // answered before get() returned: nothing went to the decoder thread
        Assert.assertEquals(1, calls.get());
        Assert.assertNull(result[0]);
    }

    @Test
    public void theVersionCheckComesFirst() throws IOException {
        final String source =
                new String(
                        Files.readAllBytes(
                                new File(
                                                "src/main/java/eu/siacs/conversations/ui/chatrix/Waveforms.java")
                                        .toPath()),
                        StandardCharsets.UTF_8);
        final int get = source.indexOf("public static void get(");
        final int check = source.indexOf("if (!decodes(Build.VERSION.SDK_INT))", get);
        Assert.assertTrue("get() checks the Android version", get >= 0 && check > get);
        Assert.assertTrue("before the cache", check < source.indexOf("MEMORY.get(key)", get));
        Assert.assertTrue("before any background work", check < source.indexOf("EXECUTOR.execute(", get));
    }
}
