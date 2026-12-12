package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class OrionHabitsTest {
    private fun at(day: Int, hour: Int): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, day, hour, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun tooLittleHistoryLearnsNothing() = assertNull(OrionHabits.learn(at(6, 9), listOf(at(5, 8) to "hello there orion")))

    @Test fun learnsStartHourPeakAndTopics() {
        val owner = (1..6).flatMap { d -> listOf(at(d, 8) to "work on the coffee site", at(d, 21) to "check voice again") }
        val p = OrionHabits.learn(at(7, 8), owner)!!
        assertEquals(8, p.typicalStartHour)
        assertEquals(listOf(8, 21), p.peakHours)
        assertTrue(p.topTopics.toString(), "coffee" in p.topTopics && "voice" in p.topTopics)
        assertTrue(p.likelyNow.contains("busiest"))
        assertTrue(OrionHabits.describe(p).contains("08:00"))
    }

    @Test fun dateWordsMakeAWindow() {
        val now = at(6, 9)
        assertEquals(at(5, 0) to at(6, 0), OrionHabits.window("what happened yesterday", now))
        assertEquals(at(3, 0) to at(4, 0), OrionHabits.window("3 days ago", now))
        assertNull(OrionHabits.window("coffee homepage", now))
    }

    @Test fun formatListsBothSides() {
        val text = OrionHabits.format(at(5, 0), listOf(at(5, 20) to "Build the coffee homepage"), emptyList())
        assertNotNull(text); assertTrue(text, text.contains("coffee homepage"))
        assertEquals("nothing recorded for that time", OrionHabits.format(at(5, 0), emptyList(), emptyList()))
    }

    @Test fun earlierAloneIsNotADateWord() {
        assertNull(OrionHabits.window("the earlier plan for the vault", 1_700_000_000_000L))
    }
}
