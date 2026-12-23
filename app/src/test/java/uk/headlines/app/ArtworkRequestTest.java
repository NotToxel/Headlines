package uk.headlines.app;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static org.junit.Assert.*;

public class ArtworkRequestTest {
    @Test public void scrollingAwayDropsQueuedWork() {
        var job = new ArtworkRequest<String>();
        Consumer<String> row = result -> fail();
        assertTrue(job.add(row, true));
        assertTrue(job.remove(row));
        assertNull(job.start());
    }

    @Test public void playerSharesQueuedWorkAndGetsFullSize() {
        var job = new ArtworkRequest<String>();
        List<String> received = new ArrayList<>();
        Consumer<String> row = result -> fail();
        assertTrue(job.add(row, true));
        assertFalse(job.add(received::add, false));
        assertFalse(job.remove(row));
        assertEquals(ArtworkRequest.Size.FULL, job.start());
        job.finish("cover");
        assertEquals(List.of("cover"), received);
    }

    @Test public void returningRowReusesRunningDownload() {
        var job = new ArtworkRequest<String>();
        List<String> received = new ArrayList<>();
        Consumer<String> row = result -> fail();
        job.add(row, true);
        assertEquals(ArtworkRequest.Size.THUMBNAIL, job.start());
        assertFalse(job.remove(row));
        assertFalse(job.add(received::add, true));
        job.finish("cover");
        assertEquals(List.of("cover"), received);
    }

    @Test public void thumbnailsDecodeFewerPixelsWithoutUpscaling() {
        assertEquals(1, ArtworkRequest.Size.THUMBNAIL.sampleSize(383));
        assertEquals(2, ArtworkRequest.Size.THUMBNAIL.sampleSize(384));
        assertEquals(8, ArtworkRequest.Size.THUMBNAIL.sampleSize(2048));
        assertEquals(4, ArtworkRequest.Size.FULL.sampleSize(2048));
    }
}
