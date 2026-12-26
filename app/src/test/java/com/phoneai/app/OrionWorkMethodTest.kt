package com.phoneai.app

import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWorkMethodTest {
    @Test fun theBriefIsShortAndCoversStagesChecksAndOutput() {
        val b = OrionWorkMethod.BLOCK
        assertTrue(b.length < 1100)
        assertTrue("stage" in b && "one check per stage" in b.lowercase() && "OUTPUT" in b)
    }
}
