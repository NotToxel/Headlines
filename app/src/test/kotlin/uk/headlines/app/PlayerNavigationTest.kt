package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class PlayerNavigationTest {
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
