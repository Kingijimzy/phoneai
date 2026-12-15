package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWorldPulseQuakeTest {
    private val now = 10_000_000_000L
    private val feed = """{"features":[
        {"properties":{"mag":4.6,"place":"10km N of Somewhere","time":${now - 2 * 3_600_000L}}},
        {"properties":{"mag":6.2,"place":"Off the coast of Chile","time":${now - 30 * 60_000L}}},
        {"properties":{"place":"no magnitude","time":1}}]}"""

    @Test fun strongestFirstAndTimed() {
        val l = OrionWorldPulse.quakes(feed, now)
        assertEquals(2, l.size)
        assertEquals("Earthquake M6.2 - Off the coast of Chile (just now)", l[0])
        assertTrue(l[1].endsWith("(2h ago)"))
    }

    @Test fun badInputIsEmpty() {
        assertTrue(OrionWorldPulse.quakes(null, now).isEmpty())
        assertTrue(OrionWorldPulse.quakes("not json", now).isEmpty())
    }

    @Test fun workingNoticeWaitsForDelay() {
        assertTrue(!OrionRuntimeNotifier.workingShouldShow(3_000L))
        assertTrue(OrionRuntimeNotifier.workingShouldShow(8_000L))
    }
}
