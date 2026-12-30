package uk.headlines.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

/** Additional possible breaks for feeds configured for sponsor detection.
 * A separately encoded insert can reset the bit reservoir and interrupt
 * the otherwise periodic MP3 padding twice. Neither signal alone is an ad.
 */
final class SponsorSplices {
    // MPEG-1 Layer III, 160 kb/s at 44.1 kHz: 522 + 22/49 bytes per frame.
    private static final int PERIOD = 49;
    private final boolean[] padding = new boolean[PERIOD];
    private int frame;
    private int previousReset = -2;
    private int lastChange = -1;
    private int start = -1;
    private int changes;
    private int end = -1;
    private int returnChanges;
    private final List<AudioProfile.Range> ranges = new ArrayList<>();

    // The same header pass can index a contiguous MPEG-1 stereo stream.
    // Skip files with gapless/seek metadata, as the extractor may trim them.
    private int[] offsets;
    long offset(int index) { return offsets[index]; }
    int frames() { return offsets != null && frame > 0 && offsets[frame] > 0 ? frame : 0; }

    // Positional reads leave the shared playback descriptor untouched.
    static SponsorSplices inspect(FileChannel channel) throws IOException {
        return inspect(channel, true);
    }

    static SponsorSplices inspect(FileChannel channel, boolean detectBreaks) throws IOException {
        SponsorSplices detector = new SponsorSplices();
        long bytes = channel.size();
        ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
        long offset = 0;
        while (!Thread.currentThread().isInterrupted()) {
            buffer.clear();
            if (channel.read(buffer, offset) < 10) break;
            buffer.flip();
            if (offset == 0 && buffer.get(0) == 'I' && buffer.get(1) == 'D' && buffer.get(2) == '3') {
                int length = 0;
                for (int i = 6; i < 10; i++) {
                    if (buffer.get(i) < 0) return detector;
                    length = length * 128 + buffer.get(i);
                }
                offset = 10L + length;
                continue;
            }
            int index = 0;
            while (index + 6 <= buffer.limit()) {
                int size = 522 + ((buffer.get(index + 2) >> 1) & 1);
                if (index + size > buffer.limit()) break;
                detector.accept(buffer, index, size, detectBreaks);
                if (detector.frame < 0) return detector;
                if (detector.frame == 1 && bytes <= 64L * 1024 * 1024) {
                    detector.offsets = new int[(int) (bytes / 522) + 1];
                }
                if (detector.offsets != null) {
                    int marker = buffer.getInt(index + 36);
                    if ((buffer.get(index + 3) & 0xc0) == 0xc0 || marker == 0x58696e67 // Xing
                            || marker == 0x496e666f || marker == 0x56425249) { // Info / VBRI
                        detector.offsets = null;
                    } else detector.offsets[detector.frame - 1] = (int) offset + index;
                }
                index += size;
            }
            if (index == 0) break;
            offset += index;
        }
        if (offset == bytes && detector.offsets != null) detector.offsets[detector.frame] = (int) offset;
        else detector.offsets = null;
        return detector;
    }

    void accept(ByteBuffer sample, int index, int size) {
        accept(sample, index, size, true);
    }

    private void accept(ByteBuffer sample, int index, int size, boolean detectBreaks) {
        if (frame < 0) return;
        if (size < 6 || (sample.get(index) & 255) != 0xff || (sample.get(index + 1) & 255) != 0xfb
                || (sample.get(index + 2) & 0xfc) != 0xa0 || size != 522 + ((sample.get(index + 2) >> 1) & 1)) {
            // Unsupported or discontinuous stream. Never restart timestamps at zero.
            frame = -1;
            return;
        }
        if (!detectBreaks) {
            frame++;
            return;
        }
        boolean reset = sample.get(index + 4) == 0 && sample.get(index + 5) >= 0;
        boolean padded = size == 523;
        boolean changed = frame >= PERIOD && padding[frame % PERIOD] != padded;
        padding[frame % PERIOD] = padded;
        if (reset && previousReset == frame - 1 && frame > 3 * PERIOD
                && (lastChange < frame - PERIOD || lastChange == frame - 1)) {
            start = frame - 1;
            changes = returnChanges = 0;
            end = -1;
        }
        if (reset) previousReset = frame;
        if (changed) lastChange = frame;
        if (start >= 0) {
            int elapsed = millis(frame - start);
            if (elapsed > 63000) start = -1;
            else if (changed) {
                if (frame - start <= PERIOD) changes++;
                else if (end >= 0) returnChanges++;
                else if (changes >= 2 && standardLength(elapsed)) {
                    end = frame;
                    returnChanges = 1;
                } else start = -1;
            }
            // Wait for the original stream to settle before reporting a break.
            if (start >= 0 && end >= 0 && frame >= end + 2 * PERIOD) {
                if (returnChanges >= 2 && lastChange < end + PERIOD) {
                    ranges.add(new AudioProfile.Range(millis(start), millis(end)));
                }
                start = -1;
            }
        }
        frame++;
    }

    private static boolean standardLength(int ms) {
        return Math.abs(ms - 15000) <= 500 || Math.abs(ms - 30000) <= 500
            || Math.abs(ms - 60000) <= 500;
    }

    private static int millis(int frames) {
        return (int) (frames * 1152000L / 44100);
    }

    List<AudioProfile.Range> ranges() { return ranges; }
}
