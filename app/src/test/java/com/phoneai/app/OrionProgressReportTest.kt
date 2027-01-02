package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionProgressReportTest {
    @Test fun aBareQuestionAsksForAReport() {
        listOf("?", "??", "status", "Where are you?", "how far now").forEach { assertTrue(it, OrionProgressReport.asks(it)) }
        assertFalse(OrionProgressReport.asks("what is this error?"))
    }

    @Test fun dueOnTheClockOrANewProvenStage() {
        assertFalse(OrionProgressReport.due(60_000, 0, 1, 1))
        assertTrue(OrionProgressReport.due(300_000, 0, 1, 1))
        assertTrue(OrionProgressReport.due(1_000, 0, 2, 1))
    }

    @Test fun aStallIsNamed() {
        val spine = OrionProjectSpine.create("Port", listOf("a", "b", "c"), emptyList(), emptyList(), 0)
        assertTrue("stage 1 of 3" in OrionProgressReport.request(12, spine, 11 * 60_000))
        assertTrue("differently" in OrionProgressReport.request(12, spine, 11 * 60_000))
        assertFalse("differently" in OrionProgressReport.request(1, spine, 60_000))
    }
}
