package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionRoundPacerTest {
    @Test fun quietEarly() = assertEquals("", OrionRoundPacer.note(3, 3, false))
    @Test fun saysPresentWhenSomethingExists() {
        val n = OrionRoundPacer.note(40, 20, true)
        assertTrue(n.contains("round 40") && n.contains("Present what exists"))
    }
    @Test fun neverHurriesARunThatIsWorking() = assertEquals("", OrionRoundPacer.note(80, 5, false))
    @Test fun saysDecideWhenNothingExists() {
        assertTrue(OrionRoundPacer.note(30, 20, false).contains("Decide now"))
    }
}
