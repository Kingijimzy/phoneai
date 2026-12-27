package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCompanionMindTest {
    private val day = 24L * 3_600_000L
    private val now = 100 * day
    private fun e(ago: Long, goal: String, outcome: String = "") = OrionJournal.Entry(now - ago, goal, outcome, "", "", false)

    @Test fun yesterdayOnlyCoversTheDayBefore() {
        val y = OrionCompanionMind.yesterday(listOf(e(2 * 3_600_000L, "today thing"), e(day + 3_600_000L, "port the kit", "built stage 1"), e(5 * day, "old")), now)
        assertEquals(1, y.size); assertTrue(y[0].startsWith("port the kit"))
    }

    @Test fun checkInPicksAThingWeMadeAndNeverAsksTwice() {
        val made = e(3 * day, "build the tracker app", "created and installed")
        assertNotNull(OrionCompanionMind.checkIn(listOf(made), emptySet(), now))
        assertNull(OrionCompanionMind.checkIn(listOf(made), setOf(made.at), now))
        assertNull(OrionCompanionMind.checkIn(listOf(e(day, "build the tracker app", "created")), emptySet(), now))
        assertNull(OrionCompanionMind.checkIn(listOf(e(3 * day, "look at the weather forecast", "reported rain")), emptySet(), now))
    }

    @Test fun composeIsEmptyWithNothingAndCarriesEverythingWhenThereIsSome() {
        assertEquals("", OrionCompanionMind.compose(emptyList(), null, null, emptyList()))
        val t = OrionCompanionMind.compose(listOf("port the kit"), e(3 * day, "build the tracker app"), "we fixed a similar gate.", listOf("review CI"))
        assertTrue(t.contains("Yesterday we")); assertTrue(t.contains("how it is going")); assertTrue(t.contains("looks familiar")); assertTrue(t.contains("usually worked on"))
    }
}
