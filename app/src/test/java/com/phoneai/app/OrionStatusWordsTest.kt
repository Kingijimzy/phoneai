package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrionStatusWordsTest {
    @Test fun onlyWholeVerdictsBecomePills() {
        assertEquals(OrionStatusWords.Tone.GOOD, OrionStatusWords.tone("**Proven**"))
        assertEquals(OrionStatusWords.Tone.WARN, OrionStatusWords.tone("Current blocker"))
        assertEquals(OrionStatusWords.Tone.BAD, OrionStatusWords.tone("Failed."))
        assertNull(OrionStatusWords.tone("Not proven"))
        assertNull(OrionStatusWords.tone("Foundations exist"))
    }
}
