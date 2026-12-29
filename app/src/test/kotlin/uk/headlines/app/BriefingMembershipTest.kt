package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefingMembershipTest {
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
