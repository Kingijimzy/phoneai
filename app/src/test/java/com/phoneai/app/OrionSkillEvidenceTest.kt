package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSkillEvidenceTest {

    @Test fun aSkillNeverRunIsUnprovenNotReliable() {
        assertEquals("unproven (0 runs)", OrionSkillEvidence.Stats(0, 0).label)
        assertEquals("unproven (1 run)", OrionSkillEvidence.Stats(1, 1).label)
    }

    @Test fun repeatedFailureIsNamedAsSuch() {
        assertEquals("unreliable (1/5)", OrionSkillEvidence.Stats(5, 1).label)
    }

    @Test fun aWorkingSkillSaysSo() {
        assertEquals("works (4/5)", OrionSkillEvidence.Stats(5, 4).label)
    }

    @Test fun ratioDecidesNotRawCounts() {
        assertTrue(OrionSkillEvidence.Stats(10, 9).ratio > OrionSkillEvidence.Stats(100, 10).ratio)
    }
}
