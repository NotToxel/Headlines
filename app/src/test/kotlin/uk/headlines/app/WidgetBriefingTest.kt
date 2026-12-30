package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class WidgetBriefingTest {
    @Test fun independentWidgetsKeepTheirOwnOrderWithoutChangingHome() {
        val home = listOf("one", "two")
        val lists = mapOf("Morning" to listOf("two", "one"), "Evening" to listOf("three"))
        fun choose(name: String?) = widgetChoice(name, home) { lists[it].orEmpty() }
        assertEquals("Morning" to listOf("two", "one"), choose("Morning"))
        assertEquals("Evening" to listOf("three"), choose("Evening"))
        assertEquals(null to home, choose("Removed"))
        assertEquals(null to home, choose(null))
        assertEquals(listOf("one", "two"), home)
    }

    @Test fun estimateAppliesEachSpeedThenRoundsOnce() {
        assertEquals(2, listeningMinutes(listOf(60 to 2f, 45 to 0.5f)))
        assertEquals(1, listeningMinutes(listOf(15 to 1f, 30 to 1f)))
        assertNull(listeningMinutes(listOf(70 to 1f, 0 to 1f)))
        assertNull(listeningMinutes(listOf(100 to Float.NaN)))
        assertNull(listeningMinutes(emptyList()))
    }

    @Test fun launchRowProtectsThePickerWhenTextGrows() {
        assertTrue(widgetIconLaunch(180, 1f))
        assertFalse(widgetIconLaunch(320, 1f))
        assertTrue(widgetIconLaunch(320, 1.5f))
        assertFalse(widgetIconLaunch(500, 2f))
    }
}
