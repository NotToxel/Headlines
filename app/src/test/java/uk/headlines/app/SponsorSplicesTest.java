package uk.headlines.app;

import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class SponsorSplicesTest {
    private SponsorSplices scan(int length, boolean reset, boolean change, boolean damaged) {
        SponsorSplices scanner = new SponsorSplices();
        ByteBuffer sample = ByteBuffer.allocate(523);
        sample.put(0, (byte) 0xff).put(1, (byte) 0xfb);
        for (int frame = 0; frame < 400 + length; frame++) {
            int offset = frame - 200;
            int phase = change && offset >= 0 && offset < length ? 1 : 0;
            int padding = (frame + phase) * 22 % 49 < 22 ? 1 : 0;
            sample.put(2, (byte) (0xa0 + 2 * padding));
            sample.put(4, (byte) (reset && (offset == 0 || offset == 1) ? 0 : 1));
            scanner.accept(sample, 0, damaged && offset == 50 ? 3 : 522 + padding);
        }
        return scanner;
    }

    @Test public void filePassSkipsId3AndLeavesPlaybackOffsetUntouched() throws Exception {
        var path = java.nio.file.Files.createTempFile("fixture", ".mp3");
        try {
            try (var out = java.nio.file.Files.newOutputStream(path)) {
                out.write(new byte[]{'I','D','3',3,0,0,0,0,1,0});
                out.write(new byte[128]);
                byte[] packet = new byte[523];
                packet[0] = (byte) 0xff;
                packet[1] = (byte) 0xfb;
                for (int frame = 0; frame < 1000; frame++) {
                    int phase = frame >= 200 && frame < 781 ? 1 : 0;
                    int pad = (frame + phase) * 22 % 49 < 22 ? 1 : 0;
                    packet[2] = (byte) (0xa0 + 2 * pad);
                    packet[4] = (byte) (frame == 200 || frame == 201 ? 0 : 1);
                    out.write(packet, 0, 522 + pad);
                }
            }
            try (var channel = java.nio.channels.FileChannel.open(path)) {
                channel.position(17);
                var index = SponsorSplices.inspect(channel, false);
                assertEquals(1000, index.frames());
                assertEquals(channel.size(), index.offset(1000));
                assertTrue(index.ranges().isEmpty());
                var stream = SponsorSplices.inspect(channel);
                assertEquals(1000, stream.frames());
                assertEquals(138, stream.offset(0));
                assertEquals(channel.size(), stream.offset(1000));
                var ranges = stream.ranges();
                assertEquals(17, channel.position());
                assertEquals(1, ranges.size());
                assertEquals(5224, ranges.get(0).from);
            }
            java.nio.file.Files.write(path, new byte[]{1}, java.nio.file.StandardOpenOption.APPEND);
            try (var channel = java.nio.channels.FileChannel.open(path)) {
                assertEquals(0, SponsorSplices.inspect(channel).frames());
            }
        } finally {
            java.nio.file.Files.deleteIfExists(path);
        }
    }

    @Test public void pairedChangesSuggestOnlyAnOptInBreak() {
        for (int frames : new int[]{581, 1155, 2300}) {
            var ranges = scan(frames, true, true, false).ranges();
            assertEquals(1, ranges.size());
            var range = ranges.get(0);
            assertEquals(5224, range.from);
            assertEquals(frames * 1152000L / 44100, range.to - range.from, 60);
            assertFalse(range.matchedPattern);
            assertFalse(range.autoSkip(false, true, false));
            assertTrue(range.autoSkip(true, false, false));
            assertFalse(range.autoSkip(true, true, true));
        }
    }

    @Test public void laterConfirmationKeepsTheEarlyUndoMarkerAndOtherInserts() {
        var matches = java.util.List.of(new AudioProfile.Range(5100, 20200, true));
        var inserts = java.util.List.of(new AudioProfile.Range(5090, 20150), new AudioProfile.Range(42000, 57000));
        var combined = AudioProfile.withInserts(matches, inserts);
        assertEquals(2, combined.size());
        assertEquals(5090, combined.get(0).from);
        assertTrue(combined.get(0).matchedPattern);
        assertTrue(combined.get(0).sameStart(5100));
        assertFalse(combined.get(0).sameStart(5800));
        assertFalse(combined.get(1).matchedPattern);
    }

    @Test public void ignoresOrdinaryAudioAndIncompleteEvidence() {
        assertTrue(scan(581, false, true, false).ranges().isEmpty());
        assertTrue(scan(581, true, false, false).ranges().isEmpty());
        assertTrue(scan(581, true, true, true).ranges().isEmpty());
        assertTrue(scan(820, true, true, false).ranges().isEmpty());
    }
}
