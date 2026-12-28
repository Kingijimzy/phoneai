package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionDispositionTest {
    private val calm = OrionAppraisal.Mood.CALM

    @Test fun aSteadyDayHasNoCaps() {
        val r = OrionDisposition.decide(calm, 5, false, 14, 80, false)
        assertEquals(OrionDisposition.UNCAPPED, r.roundCap)
        assertFalse(r.quiet)
    }

    @Test fun strainStopsEndlessLoopsAndMomentumLiftsIt() {
        assertEquals(250, OrionDisposition.decide(OrionAppraisal.Mood.STRAINED, 10, false, 14, 80, false).roundCap)
        assertEquals(250, OrionDisposition.decide(calm, 55, false, 14, 80, false).roundCap)
        assertEquals(OrionDisposition.UNCAPPED, OrionDisposition.decide(OrionAppraisal.Mood.ENGAGED, 10, false, 14, 80, false).roundCap)
    }

    @Test fun aLowBatteryCapsEvenWhenEngagedUnlessCharging() {
        assertEquals(20, OrionDisposition.decide(OrionAppraisal.Mood.ENGAGED, 0, false, 14, 12, false).roundCap)
        assertEquals(OrionDisposition.UNCAPPED, OrionDisposition.decide(OrionAppraisal.Mood.ENGAGED, 0, false, 14, 12, true).roundCap)
    }

    @Test fun nightAndTirednessMeanQuiet() {
        assertTrue(OrionDisposition.decide(calm, 0, false, 3, 80, false).quiet)
        assertTrue(OrionDisposition.decide(calm, 0, true, 15, 80, false).quiet)
    }
}
