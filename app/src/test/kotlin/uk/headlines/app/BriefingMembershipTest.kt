package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefingMembershipTest {
    @Test fun newInstallsStartEmptyAndLegacyOrderIsAnIndependentCopy() {
        val starter = listOf("local", "world", "sports")
        assertTrue(SourceCatalog.initialSelection(starter, 100, 100).isEmpty())
        assertTrue(SourceCatalog.initialSelection(starter, 0, 100).isEmpty())
        val legacy = SourceCatalog.initialSelection(starter, 100, 200)
        assertEquals(starter, legacy)
        legacy.clear()
        assertEquals(3, starter.size)
    }

    @Test fun combinesAllBriefingsOnceWithCurrentOrderFirst() {
        val ids = briefingSourceIds(listOf("b", "a"), listOf(listOf("a", "c"), listOf("b")),
            listOf(null, listOf("c", "d")))
        assertEquals(listOf("b", "a", "c", "d"), ids.toList())
    }

    @Test fun emptySelectionAndFollowingRoutineDoNotExposeCatalogue() {
        assertTrue(briefingSourceIds(emptyList(), emptyList(), listOf(null)).isEmpty())
    }

    @Test fun remainsVisibleUntilRemovedFromLastBriefing() {
        val named = listOf(listOf("a"))
        val scheduled = listOf(listOf("a"))
        assertEquals(setOf("a"), briefingSourceIds(emptyList(), named, emptyList()))
        assertEquals(setOf("a"), briefingSourceIds(emptyList(), emptyList(), scheduled))
        assertTrue(briefingSourceIds(emptyList(), emptyList(), emptyList()).isEmpty())
    }
}
