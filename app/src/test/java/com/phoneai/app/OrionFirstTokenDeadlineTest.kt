package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionFirstTokenDeadlineTest {
    @Test fun noFallbackMeansNoDeadline() =
        assertEquals(0L, OrionFirstTokenDeadline.deadlineMs(2000.0, false, false, 180000))

    @Test fun localKeylessProviderNeverCut() =
        assertEquals(0L, OrionFirstTokenDeadline.deadlineMs(2000.0, true, true, 600000))

    @Test fun fastProviderGetsFloor() =
        assertEquals(20_000L, OrionFirstTokenDeadline.deadlineMs(500.0, true, false, 180000))

    @Test fun slowProviderScalesButIsCapped() {
        assertEquals(24_000L, OrionFirstTokenDeadline.deadlineMs(6000.0, true, false, 180000))
        assertEquals(60_000L, OrionFirstTokenDeadline.deadlineMs(45000.0, true, false, 180000))
    }

    @Test fun unmeasuredUsesModerateDefault() =
        assertTrue(OrionFirstTokenDeadline.deadlineMs(null, true, false, 180000) in 20_000L..60_000L)

    @Test fun deadlineNeverExceedsReadTimeout() =
        assertEquals(0L, OrionFirstTokenDeadline.deadlineMs(null, true, false, 10_000))

    @Test fun aTypicallySlowProviderIsNeverCutBeforeItsUsualFirstToken() {
        val mean = 45_000.0
        assertTrue(OrionFirstTokenDeadline.deadlineMs(mean, true, false, 180000) >= mean)
    }
}
