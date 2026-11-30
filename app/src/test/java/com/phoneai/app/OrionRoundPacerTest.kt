package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionRoundPacerTest {
    @Test fun quietEarly() = assertEquals("", OrionRoundPacer.note(3, 3, false))
    @Test fun saysPresentWhenSomethingExists() {
        val n = OrionRoundPacer.note(6, 2, true)
        assertTrue(n.contains("round 6") && n.contains("Present what exists"))
    }
    @Test fun saysDecideWhenNothingExists() {
        assertTrue(OrionRoundPacer.note(5, 4, false).contains("Decide now"))
    }
}
