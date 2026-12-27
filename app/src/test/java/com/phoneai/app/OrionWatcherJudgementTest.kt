package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWatcherJudgementTest {
    private val h = 3_600_000L
    private fun r(key: String, kind: String, at: Long, o: String) = OrionWatcherScore.Run(key, kind, at, o)

    @Test fun settleMarksGoneItemsFixedAndStillWaitingUnresolved() {
        val runs = listOf(r("ci:a", "ci", 0, "pending"), r("fault:b", "fault", 0, "pending"), r("ci:c", "ci", 100 * h, "pending"))
        val out = OrionWatcherScore.settle(runs, setOf("fault:b"), 2 * h)
        assertEquals(listOf("fixed", "unresolved", "pending"), out.map { it.outcome }.let { listOf(it[0], it[1], "pending") })
        assertEquals("pending", OrionWatcherScore.settle(listOf(r("x", "ci", 0, "pending")), emptySet(), 10 * 60_000L)[0].outcome)
    }

    @Test fun twoFailedAttemptsInADayStopTheThird() {
        val runs = listOf(r("ci:a", "ci", 0, "unresolved"), r("ci:a", "ci", h, "unresolved"))
        assertTrue(OrionWatcherScore.blocked(runs, "ci:a", 5 * h))
        assertFalse(OrionWatcherScore.blocked(runs, "ci:a", 40 * h))
        assertFalse(OrionWatcherScore.blocked(runs, "ci:other", 5 * h))
    }

    @Test fun recurringKindsAndSummary() {
        val runs = (1..3).map { r("ci:$it", "ci", it * h, "fixed") } + r("fault:x", "fault", h, "unresolved")
        assertEquals(listOf("ci" to 3), OrionWatcherScore.recurring(runs, 5 * h))
        assertEquals("3 of 4 watcher runs fixed what they went after", OrionWatcherScore.summary(runs))
        assertEquals("no finished watcher runs yet", OrionWatcherScore.summary(emptyList()))
    }

    @Test fun briefNamesWhatHappenedAndWhatWaits() {
        val notes = listOf(OrionWatcherMemory.Note(10, "handoff", "looked into ci: failed"), OrionWatcherMemory.Note(1, "x", "old"))
        val t = OrionWatcherBrief.compose(notes, "1 of 1 watcher runs fixed what they went after", listOf(OrionSecondBrain.Item("promise", "send build", 90)), 5)
        assertTrue(t.contains("looked into ci")); assertTrue(t.contains("promise: send build")); assertFalse(t.contains("old"))
    }

    @Test fun lesserVersionIsFlaggedOnlyForBigJobs() {
        assertNotNull(OrionWatcherReview.lesserVersion("Build the full game engine", "I made a simplified version for now.", 5))
        assertNull(OrionWatcherReview.lesserVersion("Build the full game engine", "All stages built and tested.", 5))
        assertNull(OrionWatcherReview.lesserVersion("rename a file", "placeholder name for now", 5))
        assertNull(OrionWatcherReview.lesserVersion("Build the full game engine", "simplified for now", 1))
    }
}
