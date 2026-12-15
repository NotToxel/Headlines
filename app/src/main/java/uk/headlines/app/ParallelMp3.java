package uk.headlines.app;

import android.media.MediaFormat;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.BooleanSupplier;

/** Decode independently, then feed the original meter in recording order. */
final class ParallelMp3 implements AudioProfile.PcmMeter {
    // Bound decoder pressure when manual or scheduled downloads overlap.
    static final Semaphore SLOT = new Semaphore(1);
    private static final int WORKERS = 2;
    private static final int CHUNK = 980; // 25.6 seconds at 44.1 kHz
    static final int BEFORE = 16;
    private static final int AFTER = 2;
    static final int FRAME_BYTES = 1152 * 2 * Short.BYTES;
    private static final int CAPACITY = CHUNK + BEFORE + AFTER;
    private final ByteBuffer pcm = ByteBuffer.allocate(CAPACITY * FRAME_BYTES).order(ByteOrder.nativeOrder());
    private final ByteBuffer encoded = ByteBuffer.allocate(CAPACITY * 523);
    private MediaFormat format;
    private int framesSent;
    private int expectedFrames;
    private int keepFrames;
    long offset;
    int length;

    static final class Unavailable extends IOException {
        Unavailable(String message) { super(message); }
        Unavailable(Throwable cause) { super(cause); }
    }

    @Override public void configure(MediaFormat value) throws IOException {
        if (value.getInteger(MediaFormat.KEY_SAMPLE_RATE) != 44100
                || value.getInteger(MediaFormat.KEY_CHANNEL_COUNT) != 2 || AudioProfile.floatingPcm(value)) {
            throw new Unavailable("Unexpected MP3 output format");
        }
        format = value;
    }

    @Override public void add(ByteBuffer buffer, long timeUs) {
        pcm.put(buffer);
    }

    // Read on the caller thread so interrupting a worker cannot close the shared channel.
    void prepare(FileInputStream audio, SponsorSplices index, int first) throws IOException {
        int start = Math.max(0, first - BEFORE);
        int end = Math.min(first + CHUNK + AFTER, index.frames());
        expectedFrames = end - start;
        keepFrames = Math.min(first + CHUNK, index.frames()) - start;
        offset = index.offset(start);
        length = (int) (index.offset(end) - offset);
        encoded.clear();
        encoded.limit(length);
        while (encoded.hasRemaining()) {
            if (audio.getChannel().read(encoded, offset + encoded.position()) <= 0) {
                throw new Unavailable("Incomplete MP3 block");
            }
        }
        encoded.flip();
        framesSent = 0;
        pcm.clear();
    }

    long timeUs() { return framesSent * 1_152_000_000L / 44100; }

    int readBatch(ByteBuffer input) throws IOException {
        if (!encoded.hasRemaining()) return -1;
        int start = encoded.position();
        // Up to 15 complete frames fit in the usual 8 KiB codec input buffer.
        for (int n = 0; n < 15 && encoded.hasRemaining(); n++) {
            int size = 522 + ((encoded.get(encoded.position() + 2) >> 1) & 1);
            if (size > input.remaining()) break;
            input.put(encoded.array(), encoded.position(), size);
            encoded.position(encoded.position() + size);
            framesSent++;
        }
        if (encoded.position() == start) throw new Unavailable("Codec input too small");
        return encoded.position() - start;
    }

    private ParallelMp3 decode(FileInputStream audio, long deadline) throws IOException {
        AudioProfile.decode(audio, 0, deadline, this, null, this);
        if (pcm.position() != expectedFrames * FRAME_BYTES) throw new Unavailable("Unexpected MP3 sample count");
        // Exclude decoder end padding at internal cuts. Only the last block reaches the real end.
        pcm.flip();
        pcm.limit(keepFrames * FRAME_BYTES);
        return this;
    }

    static void checkOverlap(ByteBuffer pcm, byte[] tail) throws Unavailable {
        // Warm up the bit reservoir and synthesis filter, then verify the last
        // complete frame before the cut against the preceding decoder.
        if (tail.length != FRAME_BYTES || pcm.remaining() < BEFORE * FRAME_BYTES) {
            throw new Unavailable("Incomplete MP3 overlap");
        }
        pcm.position((BEFORE - 1) * FRAME_BYTES);
        for (byte value : tail) {
            if (value != pcm.get()) throw new Unavailable("MP3 decoders disagree at boundary");
        }
    }

    static void read(FileInputStream audio, SponsorSplices index, long deadline,
            AudioProfile.PcmMeter meter, BooleanSupplier closing) throws IOException {
        var pool = Executors.newFixedThreadPool(WORKERS);
        var pending = new ArrayDeque<Future<ParallelMp3>>();
        byte[] tail = new byte[FRAME_BYTES];
        ParallelMp3 block = null;
        try {
            int next = 0;
            for (int first = 0; first < index.frames(); first += CHUNK) {
                while (next < index.frames() && pending.size() < WORKERS) {
                    ParallelMp3 worker = block == null ? new ParallelMp3() : block;
                    block = null;
                    worker.prepare(audio, index, next);
                    pending.add(pool.submit(() -> worker.decode(audio, deadline)));
                    next += CHUNK;
                }
                block = pending.remove().get();
                if (first == 0) meter.configure(block.format);
                else checkOverlap(block.pcm, tail);
                System.arraycopy(block.pcm.array(), block.pcm.limit() - FRAME_BYTES, tail, 0, FRAME_BYTES);
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                meter.add(block.pcm, 0);
                if (closing != null && closing.getAsBoolean()) closing = null;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted during MP3 scan", interrupted);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw new Unavailable(failure.getCause());
        } finally {
            pool.shutdownNow();
        }
    }
}
