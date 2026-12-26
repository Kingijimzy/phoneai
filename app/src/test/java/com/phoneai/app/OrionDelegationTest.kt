package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionDelegationTest {
    private val solo = listOf("live_web_search", "fetch_url", "dev_shell")

    @Test fun quietEarly() = assertEquals("", OrionDelegation.note(1, solo, 0, 3, 0, 0))

    @Test fun reportsIdleCapacityAfterWorkingAlone() {
        val n = OrionDelegation.note(4, solo, 0, 3, 0, 0)
        assertTrue(n.contains("round 4"))
        assertTrue(n.contains("3 of 3"))
        assertTrue(n.contains("spawn_worker"))
        assertTrue(!n.contains("Only if it actually helps"))
    }

    @Test fun aLongSoloStretchGetsAConcreteSplitInstruction() {
        val many = List(7) { "dev_shell" }
        assertTrue(OrionDelegation.note(4, many, 0, 3, 0, 0).contains("Split what is left into 2-4 independent objectives"))
        assertTrue(!OrionDelegation.note(4, solo, 0, 3, 0, 0).contains("Split what is left"))
    }

    @Test fun silentOnceHeHasDelegated() =
        assertEquals("", OrionDelegation.note(5, solo + "spawn_worker", 1, 3, 1, 0))

    @Test fun silentWhenNoCapacityIsFree() =
        assertEquals("", OrionDelegation.note(5, solo, 3, 3, 3, 0))

    @Test fun lifetimeCountsFeedTheNote() {
        OrionDelegation.reset()
        OrionDelegation.noteCall("spawn_worker"); OrionDelegation.noteCall("ask_agent"); OrionDelegation.noteCall("shell")
        assertEquals(1, OrionDelegation.sessionSpawned())
        assertEquals(1, OrionDelegation.sessionAsked())
        OrionDelegation.reset()
    }
}

class OrionDelegationReviewTest {
    @Test fun nothingOutstandingIsSilent() = assertEquals("", OrionDelegation.reviewNote(emptyList()))

    @Test fun namesTheWorkersNotYetRead() {
        val n = OrionDelegation.reviewNote(listOf(Triple("w1", "research prices", "running"), Triple("w2", "build site", "done")))
        assertTrue(n.contains("2 worker(s)"))
        assertTrue(n.contains("w1") && n.contains("w2"))
        assertTrue(n.contains("worker_result"))
    }
}
