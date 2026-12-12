package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionRetryCoachTest {

    @Test
    fun aVisionRouteIsToldToStopAfterTwoFailuresNotSix() {
        val coach = OrionRetryCoach()
        assertEquals("", coach.after("sketch_screen", true))
        val second = coach.after("sketch_screen", true)
        assertTrue("second failure must end the route", second.contains("Stop retrying"))
        assertTrue(second.contains("2 times"))
    }

    @Test
    fun anOrdinaryRouteStillGetsThreeTriesBeforeTheCoach() {
        val coach = OrionRetryCoach()
        assertEquals("", coach.after("shell", true))
        assertEquals("", coach.after("shell", true))
        assertTrue(coach.after("shell", true).contains("failed 3 times"))
    }

    @Test
    fun aSuccessClearsTheStreakSoTheCeilingIsNotPermanent() {
        val coach = OrionRetryCoach()
        coach.after("click", true)
        assertEquals("", coach.after("click", false))
        // A fresh failure after a success must start the count over, not trip immediately.
        assertEquals("", coach.after("click", true))
    }

    @Test
    fun theStopInstructionAlsoOffersAVisibleRouteInsteadOfOnlyRefusing() {
        val coach = OrionRetryCoach()
        coach.after("point_at", true)
        val stopped = coach.after("point_at", true)
        assertTrue(stopped.contains("different route") || stopped.contains("capability is missing"))
        assertTrue(stopped.contains("read_screen") || stopped.contains("screen does not contain it"))
    }
}
