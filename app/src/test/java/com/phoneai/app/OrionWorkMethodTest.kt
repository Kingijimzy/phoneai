package com.phoneai.app

import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWorkMethodTest {
    @Test fun theBriefIsShortAndCoversStagesChecksAndOutput() {
        val b = OrionWorkMethod.BLOCK
        assertTrue(b.length < 1600)
        assertTrue("stage" in b && "one check per stage" in b.lowercase() && "OUTPUT" in b && "spawn_worker" in b)
    }
}
