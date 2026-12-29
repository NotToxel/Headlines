package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewElapsedTest {
    @Test fun elapsedIsRelativeToThePreviewAndClampedAcrossSeeks() {
        assertEquals(0, previewElapsed(1000, 60000, 15000))
        assertEquals(1234, previewElapsed(61234, 60000, 15000))
        assertEquals(15000, previewElapsed(99000, 60000, 15000))
    }

    @Test fun fullTrackAndUnknownDurationsAreSafe() {
        assertEquals(3000, previewElapsed(3000, 0, 10000))
        assertEquals(0, previewElapsed(3000, 0, -1))
    }
}
