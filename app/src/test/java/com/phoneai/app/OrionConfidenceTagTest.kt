package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OrionConfidenceTagTest {
    @Test fun aTagWithAnExplanationIsStrippedAndStillRead() {
        val r = OrionMetacognition.parse("Done.\n\n[confidence: 88 — install and process state are measured; the rest is unproven]")
        assertEquals(88, r.confidence)
        assertFalse(r.text.contains("confidence"))
        assertEquals("Done.", r.text.trim())
    }

    @Test fun thePlainTagStillWorks() {
        val r = OrionMetacognition.parse("All good.\n[confidence: 95]")
        assertEquals(95, r.confidence)
        assertEquals("All good.", r.text.trim())
    }
}
