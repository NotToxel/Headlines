package uk.headlines.app;

import org.junit.Test;

import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.Assert.*;

public class ParallelMp3Test {
    @Test public void overlapMustBeIdenticalAndIsConsumedExactlyOnce() throws Exception {
        int size = ParallelMp3.FRAME_BYTES;
        int boundary = size * ParallelMp3.BEFORE;
        var pcm = ByteBuffer.allocate(boundary + size);
        byte[] tail = new byte[size];
        Arrays.fill(tail, (byte) 13);
        pcm.position(boundary - size);
        pcm.put(tail).put((byte) 42).rewind();
        ParallelMp3.checkOverlap(pcm, tail);
        assertEquals(boundary, pcm.position());
        assertEquals(42, pcm.get());

        pcm.rewind();
        pcm.put(boundary - 1, (byte) 12);
        assertThrows(ParallelMp3.Unavailable.class, () -> ParallelMp3.checkOverlap(pcm, tail));
        assertThrows(ParallelMp3.Unavailable.class,
            () -> ParallelMp3.checkOverlap(ByteBuffer.allocate(boundary - 1), tail));
    }

    @Test public void codecBatchesKeepWholeFramesAndTimestamps() throws Exception {
        var path = Files.createTempFile("frames", ".mp3");
        try {
            var original = ByteBuffer.allocate(20 * 523);
            for (int i = 0; i < 20; i++) {
                int start = original.position();
                original.put((byte) 0xff).put((byte) 0xfb).put((byte) (0xa0 | (i % 2) << 1));
                original.put((byte) 0x40).put((byte) i);
                original.position(start + 522 + i % 2);
            }
            byte[] bytes = Arrays.copyOf(original.array(), original.position());
            Files.write(path, bytes);
            try (var audio = new FileInputStream(path.toFile())) {
                var index = SponsorSplices.inspect(audio.getChannel());
                var block = new ParallelMp3();
                block.prepare(audio, index, 0);
                assertEquals(0, block.timeUs());
                assertThrows(ParallelMp3.Unavailable.class, () -> block.readBatch(ByteBuffer.allocate(521)));
                var joined = ByteBuffer.allocate(bytes.length);
                joined.limit(1044);
                assertEquals(522, block.readBatch(joined));
                assertEquals(1152000000L / 44100, block.timeUs());
                joined.limit(joined.capacity());
                assertEquals(15 * 522 + 8, block.readBatch(joined));
                assertEquals(4 * 522 + 2, block.readBatch(joined));
                assertEquals(-1, block.readBatch(joined));
                assertArrayEquals(bytes, joined.array());
                assertEquals(0, audio.getChannel().position());
            }
            for (int tag : new int[]{0x58696e67, 0x496e666f, 0x56425249}) {
                ByteBuffer.wrap(bytes).putInt(36, tag);
                Files.write(path, bytes);
                try (var input = new FileInputStream(path.toFile())) {
                    assertEquals(0, SponsorSplices.inspect(input.getChannel()).frames());
                }
            }
        } finally {
            Files.deleteIfExists(path);
        }
    }
}
