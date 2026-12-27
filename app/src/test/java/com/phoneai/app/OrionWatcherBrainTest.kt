package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWatcherBrainTest {
    private fun i(k: String, s: Int) = OrionSecondBrain.Item(k, "x", s)

    @Test fun picksTopActionableItemAndLeavesPromisesToTheResumeTick() {
        assertEquals("ci", OrionWatcherBrain.choose(listOf(i("promise", 99), i("fault", 60), i("ci", 85)), false)!!.kind)
        assertNull(OrionWatcherBrain.choose(listOf(i("promise", 99), i("unfinished job", 70)), false))
    }

    @Test fun periodicSweepCoversEverythingConnectedWhenNothingElseWaits() {
        val s = OrionWatcherBrain.choose(emptyList(), true)!!
        assertEquals("sweep", s.kind)
        assertTrue(OrionWatcherBrain.objectiveFor(s)!!.contains("Gmail"))
    }

    @Test fun objectivesCarryTheRoleAndTheStandingLimits() {
        val o = OrionWatcherBrain.objectiveFor(i("ci", 85))!!
        assertTrue(o.startsWith("WATCHER BRAIN")); assertTrue(o.contains("main"))
        assertNotNull(OrionWatcherBrain.objectiveFor(i("fault", 60)))
        assertNull(OrionWatcherBrain.objectiveFor(i("promise", 90)))
    }
}
