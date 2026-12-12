package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionOwnLogTest {
    private val hour = 3_600_000L
    private fun e(at: Long, kind: String, text: String) = OrionOwnLog.Entry(at, kind, text)

    @Test fun quietStepsAndBlankTextAreNotRecorded() {
        assertTrue(OrionOwnLog.appended(emptyList(), e(1, "using", "open_app")).isEmpty())
        assertTrue(OrionOwnLog.appended(emptyList(), e(1, "recovered", "  ")).isEmpty())
    }

    @Test fun anImmediateRepeatIsDroppedAndTheLogIsBounded() {
        val one = OrionOwnLog.appended(emptyList(), e(1, "recovered", "x"))
        assertEquals(1, OrionOwnLog.appended(one, e(2, "recovered", "x")).size)
        var log = emptyList<OrionOwnLog.Entry>()
        repeat(OrionOwnLog.MAX + 20) { log = OrionOwnLog.appended(log, e(it.toLong(), "k", "n$it")) }
        assertEquals(OrionOwnLog.MAX, log.size)
        assertEquals("n${OrionOwnLog.MAX + 19}", log.last().text)
    }

    @Test fun linesReadAsClockOrDayWord() {
        val midnight = 20_000L * 24 * hour
        val now = midnight + 15 * hour
        assertEquals("09:30 · spoke first — hi", OrionOwnLog.describe(e(midnight + 9 * hour + 30 * 60_000L, "spoke first", "hi"), now, 0L))
        assertTrue(OrionOwnLog.describe(e(midnight - 2 * hour, "k", "t"), now, 0L).startsWith("yesterday 22:00"))
        assertTrue(OrionOwnLog.describe(e(midnight - 3 * 24 * hour, "k", "t"), now, 0L).startsWith("3d ago"))
    }
}
