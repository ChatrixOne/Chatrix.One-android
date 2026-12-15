package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import androidx.annotation.Nullable;
import com.google.common.hash.Hashing;
import eu.siacs.conversations.Config;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chatrix.One: loudness levels of a voice message for {@link WaveformSeekBar}. The audio file is
 * decoded once on a background thread; the result is kept in memory and as a tiny file in the
 * private app cache so scrolling stays smooth.
 */
public final class Waveforms {

    public interface Callback {
        void onWaveform(@Nullable float[] levels);
    }

    /** Number of stored levels; the view merges them into however many bars fit. */
    private static final int BINS = 64;

    /** Longer recordings are not decoded (they keep the flat row of bars). */
    private static final long MAX_DURATION_US = 15L * 60 * 1_000_000;

    private static final long TIMEOUT_US = 10_000;

    /** Rounds without output (about 5 s at TIMEOUT_US) after which the decoder counts as quiet. */
    private static final int MAX_IDLE_ROUNDS = 500;

    /** No file gets more decoding time than this, whatever it claims or contains. */
    private static final long MAX_DECODE_NANOS = TimeUnit.SECONDS.toNanos(10);

    /** v2: cache files named by SHA-256 (the old 32-bit hash could collide). */
    private static final String CACHE_DIR = "chatrix_waveforms_v2";
    /** At most 2000 waveforms (8 MB in 4 KB blocks); the ones used longest ago go first. */
    private static final CacheLimit CACHE_LIMIT = new CacheLimit(8L * 1024 * 1024, 2000, 50);

    private static final AtomicBoolean OLD_CACHE_REMOVED = new AtomicBoolean(false);

    private static final LruCache<String, float[]> MEMORY = new LruCache<>(256);

    /**
     * Files that could not be decoded, so they are not decoded again on every bind while the app
     * runs (ultrareview 2026-11-27: one bad file kept the single decode thread busy). Tried once
     * more after an app restart.
     */
    private static final Failures FAILED = new Failures(256);
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Waveforms() {}

    /**
     * Whether waveforms are decoded on this Android version. Not below Android 7 (audit
     * 2026-12-15, S6-2): there MediaExtractor parses inside the app's own process, and a received
     * WAV that claims 0 channels crashed the app natively (divide by zero in Android 6's WAV
     * parser; tested on the emulator), again every time the chat was shown. Android 6's in-process
     * media parsers also had the 2015 "Stagefright" bugs, so untrusted files stay away from them in
     * every format. From Android 7 the parsing runs in a separate system process (Android 9 and 17
     * handled the same file). Below that, voice messages show flat bars.
     */
    static boolean decodes(final int sdk) {
        return sdk >= Build.VERSION_CODES.N;
    }

    /** Calls back on the main thread; immediately if already known. Null if not decodable. */
    public static void get(final Context context, final File file, final Callback callback) {
        if (!decodes(Build.VERSION.SDK_INT)) {
            callback.onWaveform(null); // flat bars, see decodes()
            return;
        }
        final File cacheDir = new File(context.getCacheDir(), CACHE_DIR);
        if (OLD_CACHE_REMOVED.compareAndSet(false, true)) {
            final File old = new File(context.getCacheDir(), "chatrix_waveforms");
            EXECUTOR.execute(
                    () -> {
                        final File[] files = old.listFiles();
                        if (files != null) {
                            for (final File f : files) {
                                //noinspection ResultOfMethodCallIgnored
                                f.delete();
                            }
                        }
                        //noinspection ResultOfMethodCallIgnored
                        old.delete();
                    });
        }
        final String key = key(file);
        final float[] cached = MEMORY.get(key);
        if (cached != null) {
            callback.onWaveform(cached);
            return;
        }
        if (FAILED.contains(key)) {
            callback.onWaveform(null);
            return;
        }
        EXECUTOR.execute(
                () -> {
                    final float[] result = load(file, key, cacheDir, Waveforms::decode);
                    MAIN.post(() -> callback.onWaveform(result));
                });
    }

    interface Decoder {
        @Nullable
        Decoded decode(File file);
    }

    /** Background part of {@link #get}: memory, disk cache, then the decoder (once per failure). */
    @Nullable
    static float[] load(
            final File file, final String key, final File cacheDir, final Decoder decoder) {
        float[] levels = MEMORY.get(key);
        if (levels == null) {
            levels = readDiskCache(cacheDir, key);
        }
        // a missing file may still be on its way: that is no failure
        if (levels == null && !FAILED.contains(key) && file.exists()) {
            final Decoded decoded = decoder.decode(file);
            if (decoded != null) {
                levels = decoded.levels();
                if (decoded.finished()) { // a cut-short one is tried again next start
                    writeDiskCache(cacheDir, key, levels);
                }
            } else {
                FAILED.add(key);
            }
        }
        if (levels != null) {
            MEMORY.put(key, levels);
        }
        return levels;
    }

    /** At most {@code max} keys; the one looked at longest ago goes first. Thread-safe. */
    static final class Failures {

        private final LinkedHashMap<String, Boolean> keys;

        Failures(final int max) {
            this.keys =
                    new LinkedHashMap<>(16, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(
                                final Map.Entry<String, Boolean> eldest) {
                            return size() > max;
                        }
                    };
        }

        synchronized boolean contains(final String key) {
            return keys.get(key) != null;
        }

        synchronized void add(final String key) {
            keys.put(key, Boolean.TRUE);
        }

        synchronized int size() {
            return keys.size();
        }
    }

    static String key(final File file) {
        return file.getAbsolutePath() + ':' + file.length() + ':' + file.lastModified();
    }

    @Nullable
    private static File cacheFile(final File dir, final String key) {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return null;
        }
        return new File(dir, Hashing.sha256().hashString(key, StandardCharsets.UTF_8) + ".wf");
    }

    @Nullable
    private static float[] readDiskCache(final File dir, final String key) {
        final File file = cacheFile(dir, key);
        if (file == null || file.length() != BINS) {
            return null;
        }
        try {
            // java.io, not java.nio.file: that only exists from Android 8 (S4-7, minSdk is 23)
            final byte[] bytes = new byte[BINS];
            try (final DataInputStream in = new DataInputStream(new FileInputStream(file))) {
                in.readFully(bytes);
            }
            final float[] levels = new float[BINS];
            for (int i = 0; i < BINS; ++i) {
                levels[i] = (bytes[i] & 0xff) / 255f;
            }
            CacheLimit.touch(file); // used now: removed last when the cache is full
            return levels;
        } catch (final Exception e) {
            return null;
        }
    }

    private static void writeDiskCache(final File dir, final String key, final float[] levels) {
        final File file = cacheFile(dir, key);
        if (file == null) {
            return;
        }
        final byte[] bytes = new byte[levels.length];
        for (int i = 0; i < levels.length; ++i) {
            bytes[i] = (byte) Math.round(Math.max(0f, Math.min(1f, levels[i])) * 255f);
        }
        try {
            try (final FileOutputStream out = new FileOutputStream(file)) {
                out.write(bytes);
            }
            CACHE_LIMIT.afterWrite(dir);
        } catch (final Exception e) {
            Log.d(Config.LOGTAG, "could not cache waveform", e);
        }
    }

    /** Peak level per bin; {@code finished} false if decoding stopped before the end. */
    record Decoded(float[] levels, boolean finished) {}

    /**
     * Whether the decoder got through the whole file, so the waveform may be cached for good.
     * Ultrareview 2026-11-26: one cut short by the time limit was cached as if complete, and a
     * long voice message kept a waveform that turns flat (looks silent) partway through.
     *
     * @param outputDone the decoder reported the end (or passed the declared duration)
     * @param inputDone all of the file was handed to the decoder
     * @param outOfTime the time limit stopped it; otherwise the decoder went quiet (idle limit),
     *     which after the last input is the end on decoders that never send the end flag
     */
    static boolean finished(
            final boolean outputDone, final boolean inputDone, final boolean outOfTime) {
        return outputDone || inputDone && !outOfTime;
    }

    /** Peak level per bin, scaled so the loudest bin is 1. */
    @Nullable
    private static Decoded decode(final File file) {
        final MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); ++i) {
                final MediaFormat f = extractor.getTrackFormat(i);
                final String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(i);
                    format = f;
                    break;
                }
            }
            if (format == null || !format.containsKey(MediaFormat.KEY_DURATION)) {
                return null;
            }
            final long durationUs = format.getLong(MediaFormat.KEY_DURATION);
            if (durationUs <= 0 || durationUs > MAX_DURATION_US) {
                return null;
            }
            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);

            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();

            final float[] peaks = new float[BINS];
            // the declared duration is only a claim: stop a second after it, or at the time limit
            final long deadline = System.nanoTime() + MAX_DECODE_NANOS;
            final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            int idle = 0;
            while (!outputDone && idle < MAX_IDLE_ROUNDS && System.nanoTime() < deadline) {
                if (!inputDone) {
                    final int in = codec.dequeueInputBuffer(TIMEOUT_US);
                    if (in >= 0) {
                        final ByteBuffer buffer = codec.getInputBuffer(in);
                        final int size = buffer == null ? -1 : extractor.readSampleData(buffer, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(
                                    in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(in, 0, size, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                final int out = codec.dequeueOutputBuffer(info, TIMEOUT_US);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    final MediaFormat f = codec.getOutputFormat();
                    sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (out >= 0) {
                    idle = 0;
                    final ByteBuffer buffer = codec.getOutputBuffer(out);
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset);
                        buffer.limit(info.offset + info.size);
                        final ShortBuffer pcm = buffer.order(ByteOrder.nativeOrder()).asShortBuffer();
                        final int frames = pcm.remaining() / Math.max(1, channels);
                        for (int frame = 0; frame < frames; ++frame) {
                            final long t =
                                    info.presentationTimeUs + frame * 1_000_000L / sampleRate;
                            final int bin =
                                    (int) Math.min(BINS - 1, Math.max(0, t * BINS / durationUs));
                            for (int c = 0; c < channels; ++c) {
                                final float v =
                                        Math.abs(pcm.get(frame * channels + c)) / 32768f;
                                if (v > peaks[bin]) {
                                    peaks[bin] = v;
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            || info.presentationTimeUs > durationUs + 1_000_000) {
                        outputDone = true;
                    }
                } else {
                    ++idle;
                }
            }
            float max = 0;
            for (final float p : peaks) {
                max = Math.max(max, p);
            }
            if (max <= 0) {
                return null;
            }
            for (int i = 0; i < BINS; ++i) {
                // square root keeps quiet parts visible next to loud ones
                peaks[i] = (float) Math.sqrt(peaks[i] / max);
            }
            // the loop ends at the end, at the idle limit, or else at the time limit
            final boolean outOfTime = !outputDone && idle < MAX_IDLE_ROUNDS;
            return new Decoded(peaks, finished(outputDone, inputDone, outOfTime));
        } catch (final Exception e) {
            Log.d(Config.LOGTAG, "could not decode waveform of " + file, e);
            return null;
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (final Exception ignored) {
                }
                codec.release();
            }
            extractor.release();
        }
    }
}
