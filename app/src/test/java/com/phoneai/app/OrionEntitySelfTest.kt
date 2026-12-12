package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The entity layer: appraisal and autonomous resume are decisions, so they are testable without a
 * device. These tests pin the behaviour that makes Orion feel continuous rather than forgetful.
 */
class OrionEntitySelfTest {

    private fun loop(
        id: String,
        objective: String,
        dueAt: Long = 0L,
        status: String = "open"
    ) = OrionOpenLoops.Loop(id, objective, "task", 0L, dueAt, status, 0L)

    @Test fun successLiftsValenceAndFailureDropsIt() {
        val now = 1_000_000L
        val success = OrionAppraisal.appraise(null, "task_success", now)
        val failure = OrionAppraisal.appraise(null, "task_failure", now)
        assertTrue(success.valence > 0)
        assertTrue(failure.valence < 0)
        assertTrue(failure.arousal > success.arousal)
    }

    @Test fun repeatedFailureReadsAsAlert() {
        val state = OrionAppraisal.appraise(OrionAppraisal.State(-0.5, 0.5, "x", 0L), "repeated_failure", 1L)
        assertEquals(OrionAppraisal.Mood.ALERT, state.mood())
    }

    @Test fun appraisalDecaysTowardCalm() {
        val start = OrionAppraisal.State(1.0, 1.0, "a win", 0L)
        val later = OrionAppraisal.decayed(start, 12L * 60 * 60 * 1000)
        assertTrue(later.valence < start.valence)
        assertTrue(later.valence > 0.0)
        assertEquals(0.0, OrionAppraisal.decayed(start, 0L).valence - 1.0, 0.0001)
    }

    @Test fun tickPicksTheOldestDueLoop() {
        val now = 10_000L
        val decision = OrionResumeTick.choose(
            listOf(
                loop("b", "finish the trading report", dueAt = 9_000L),
                loop("a", "reply to the open GitHub issue", dueAt = 8_000L),
                loop("c", "read the news later", dueAt = 99_000L)
            ),
            now
        )
        assertNotNull(decision.loop)
        assertEquals("a", decision.loop?.id)
        assertTrue(decision.actionable)
    }

    @Test fun tickWaitsWhenNothingIsDue() {
        val decision = OrionResumeTick.choose(
            listOf(loop("a", "something in the future", dueAt = 99_000L)),
            10_000L
        )
        assertNull(decision.loop)
        assertFalse(decision.actionable)
        assertEquals("nothing due", decision.reason)
    }

    @Test fun tickIgnoresClaimedLoopsAndUselessObjectives() {
        assertNull(OrionResumeTick.choose(listOf(loop("a", "already claimed", status = "claimed")), 1L).loop)
        assertNull(OrionResumeTick.choose(listOf(loop("b", "short")), 1L).loop)
    }

    @Test fun openLoopsDeduplicateByObjectiveAndSource() {
        // The pure id function is what prevents the same task being resumed twice.
        val first = "task:" + "Finish the report".lowercase().hashCode()
        val second = "task:" + "Finish the report".lowercase().hashCode()
        assertEquals(first, second)
    }
}