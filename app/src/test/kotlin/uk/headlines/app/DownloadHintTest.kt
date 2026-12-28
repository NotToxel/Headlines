package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadHintTest {
    @Test fun hidesMatchingAndRoundedTotals() {
        assertNull(downloadHint(Bulletins.Storage(1000, 1000, 0), "1 KB", "1 KB"))
        assertNull(downloadHint(Bulletins.Storage(1000, 1001, 0), "1 KB", "1 KB"))
        assertNull(downloadHint(Bulletins.Storage(1000, 0, 0), "1 KB", "0 B"))
    }

    @Test fun distinguishesDifferentSelectionsFromIncompleteEstimates() {
        assertEquals(R.string.queue_estimate, downloadHint(Bulletins.Storage(2000, 1000, 0), "2 KB", "1 KB"))
        assertEquals(R.string.queue_incomplete_size, downloadHint(Bulletins.Storage(1000, 1000, 1), "1 KB", "1 KB"))
        assertEquals(R.string.queue_incomplete_size, downloadHint(Bulletins.Storage(0, 0, 2), "0 B", "0 B"))
    }
}
