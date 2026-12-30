package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class PlayerNavigationTest {
    @Test fun promoteAndUndoDoNotChangePlayingOrHistory() {
        val queue = mutableListOf("heard", "active", "first", "second", "third")
        assertTrue(QueueEdit.apply(queue, 1, 4, 2))
        assertEquals(listOf("heard", "active", "third", "first", "second"), queue)
        val removal = QueueEdit.Removed(3, queue.removeAt(3))
        assertFalse(removal.restore(queue, 3))
        assertTrue(removal.restore(queue, 1))
        assertFalse(removal.restore(queue, 1))
        assertEquals(listOf("heard", "active", "third", "first", "second"), queue)
        assertFalse(QueueEdit.Removed(9, "other").restore(queue, 1))
    }

    @Test fun chapterControlsRespectFirstLastAndRestartBoundary() {
        val rows = listOf(Cue(500, "opening"), Cue(6000, "second"), Cue(11000, "closing"))
        assertNull(chapterTarget(rows, 0, false))
        assertEquals(500L, chapterTarget(rows, 0, true))
        assertEquals(6000L, chapterTarget(rows, 500, true))
        assertEquals(500L, chapterTarget(rows, 8999, false))
        assertEquals(6000L, chapterTarget(rows, 9000, false))
        assertNull(chapterTarget(rows, 11000, true))
        assertNull(chapterTarget(emptyList(), 11000, false))
    }

    @Test fun resumeContextAvoidsSkippedRangesAndShortInterruptions() {
        fun resume(elapsed: Long, vararg edits: AudioProfile.Range) =
            EditionPosition.withContext(20000, 500000, 500000 + elapsed, edits.toList())
        assertEquals(20000, resume(-1))
        assertEquals(20000, resume(29999))
        assertEquals(17000, resume(30000))
        assertEquals(17000, resume(299999))
        assertEquals(13000, resume(300000))
        assertEquals(19000, resume(300000, AudioProfile.Range(12000, 15000), AudioProfile.Range(18000, 19000)))
        assertEquals(20000, resume(300000, AudioProfile.Range(17000, 21000)))
        assertEquals(20000, EditionPosition.withContext(20000, -1, 500000, emptyList()))
        assertEquals(0, EditionPosition.withContext(2000, 1, 500000, emptyList()))
    }

    @Test fun editingUpcomingKeepsCurrentAndHistory() {
        val queue = mutableListOf("heard", "playing", "first", "second", "last")
        assertFalse(QueueEdit.apply(queue, 1, 0, null))
        assertFalse(QueueEdit.apply(queue, 1, 1, 3))
        assertFalse(QueueEdit.apply(queue, 1, 3, 1))
        assertFalse(QueueEdit.apply(queue, 1, 3, -1))
        assertFalse(QueueEdit.apply(queue, 1, 5, null))
        assertTrue(QueueEdit.apply(queue, 1, 2, 4))
        assertTrue(QueueEdit.apply(queue, 1, 3, null))
        assertEquals(listOf("heard", "playing", "second", "first"), queue)
    }

    @Test fun idleBriefingCanMoveFirstAndLast() {
        val queue = mutableListOf("a", "b", "c")
        assertTrue(QueueEdit.apply(queue, -1, 2, 0))
        assertEquals(listOf("c", "a", "b"), queue)
        assertTrue(QueueEdit.apply(queue, -1, 0, 2))
        assertEquals(listOf("a", "b", "c"), queue)
    }

    @Test fun searchRetainsOriginalTimestampsAndIgnoresCase() {
        val rows = listOf(Cue(0, "First", 500), Cue(700, "A Story", 1000), Cue(-1, "Story"))
        val matches = matchingCues(rows, " story ")
        assertEquals(rows.drop(1), matches)
        assertEquals(0, activeCue(matches, 700))
        assertEquals(-1, activeCue(matches, 1000))
        assertEquals(-1, activeCue(rows, 600))
        assertSame(rows, matchingCues(rows, " "))
    }

    @Test fun chapterChangesAtExactBoundary() {
        val chapters = listOf(Cue(200, "One"), Cue(400, "Two"))
        assertEquals(-1, activeCue(chapters, 199))
        assertEquals(0, activeCue(chapters, 399))
        assertEquals(1, activeCue(chapters, 400))
    }
}
