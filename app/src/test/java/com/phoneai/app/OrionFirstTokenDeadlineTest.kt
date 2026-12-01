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
        assertEquals(12_000L, OrionFirstTokenDeadline.deadlineMs(500.0, true, false, 180000))

    @Test fun slowProviderScalesButIsCapped() {
        assertEquals(20_000L, OrionFirstTokenDeadline.deadlineMs(5000.0, true, false, 180000))
        assertEquals(25_000L, OrionFirstTokenDeadline.deadlineMs(40000.0, true, false, 180000))
    }

    @Test fun unmeasuredUsesModerateDefault() =
        assertTrue(OrionFirstTokenDeadline.deadlineMs(null, true, false, 180000) in 12_000L..25_000L)

    @Test fun deadlineNeverExceedsReadTimeout() =
        assertEquals(0L, OrionFirstTokenDeadline.deadlineMs(null, true, false, 10_000))
}
