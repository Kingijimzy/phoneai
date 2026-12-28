package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrionDrainLogTest {
    private val h = 3_600_000L
    @Test fun measuresPercentPerHourWhenUnplugged() {
        val s = listOf(OrionDrainLog.Sample(0, 80, false), OrionDrainLog.Sample(h, 76, false), OrionDrainLog.Sample(2 * h, 72, false))
        assertEquals(4.0, OrionDrainLog.drainPerHour(s)!!, 0.01)
    }
    @Test fun chargingStretchesAreIgnored() {
        val s = listOf(OrionDrainLog.Sample(0, 50, true), OrionDrainLog.Sample(h, 90, true), OrionDrainLog.Sample(2 * h, 88, false))
        assertNull(OrionDrainLog.drainPerHour(s))
    }
    @Test fun tooLittleDataGivesNothing() = assertNull(OrionDrainLog.drainPerHour(listOf(OrionDrainLog.Sample(0, 80, false), OrionDrainLog.Sample(600_000, 79, false))))
}
