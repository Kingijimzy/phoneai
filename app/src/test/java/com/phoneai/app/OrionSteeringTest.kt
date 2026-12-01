package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionSteeringTest {
    @Test fun drainsInOrderAndEmpties() {
        OrionSteering.drain()
        OrionSteering.offer("  stop, use python  ")
        OrionSteering.offer("")
        OrionSteering.offer("and show me")
        assertTrue(OrionSteering.hasPending())
        assertEquals(listOf("stop, use python", "and show me"), OrionSteering.drain())
        assertFalse(OrionSteering.hasPending())
        assertTrue(OrionSteering.drain().isEmpty())
    }

    @Test fun promptCarriesHisWordsAndLetsTheModelDecide() {
        val p = OrionSteering.prompt(listOf("Run it, I can't open it"))
        assertTrue(p.contains("Run it, I can't open it"))
        assertTrue(p.contains("change course"))
    }
}
