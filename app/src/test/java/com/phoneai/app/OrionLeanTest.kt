package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionLeanTest {
    @Test fun primeObjectiveIsShortAndHasTheThoughtStep() {
        assertTrue(OrionLean.PRIME.length < 1800)
        assertTrue(OrionLean.PRIME.contains("[THOUGHT]"))
        assertTrue(OrionLean.PRIME.contains("recall"))
    }

    @Test fun voiceAnswersThePersonBeforeReporting() {
        assertTrue(OrionLean.VOICE.length < 900)
        assertTrue(OrionLean.VOICE.contains("answer HIM first"))
        assertTrue(OrionLean.VOICE.contains("guess"))
    }
}
