package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Stuck" must be a measurement, not a feeling. These tests pin the arithmetic that lets code notice
 * no progress and end the run honestly.
 */
class OrionProgressTrackerTest {

    private fun tracker() = OrionProgressTracker().apply { beginIfNew("build the thing", now = 0L) }

    @Test fun repeatingTheSameOutcomeBecomesStuckThenStops() {
        val t = tracker()
        var now = 0L
        // The first observation establishes the round hash; each identical one after it counts.
        repeat(OrionProgressTracker.NO_PROGRESS_WARN + 1) {
            now += 1000
            t.round(now)
            t.record("shell", JSONObject().put("command", "ls"), "same output", failed = false, now = now)
        }
        assertEquals(OrionProgressTracker.Verdict.CHANGE_ROUTE, t.verdict(now))
        repeat(3) {
            now += 1000
            t.round(now)
            t.record("shell", JSONObject().put("command", "ls"), "same output", failed = false, now = now)
        }
        assertEquals(OrionProgressTracker.Verdict.STOP, t.verdict(now))
    }

    @Test fun aChangingResultCountsAsProgress() {
        val t = tracker()
        t.round(1)
        t.record("shell", JSONObject().put("command", "ls"), "first", false, 1)
        t.round(2)
        t.record("shell", JSONObject().put("command", "ls"), "second", false, 2)
        assertEquals(OrionProgressTracker.Verdict.CONTINUE, t.verdict(2))
    }

    @Test fun repeatedFailingApproachAsksForARouteChange() {
        val t = tracker()
        repeat(OrionProgressTracker.MAX_REPEAT_FAILURES) { i ->
            t.round(i.toLong())
            t.record("fetch_url", JSONObject().put("url", "https://x"), "error: 403", true, i.toLong())
        }
        assertTrue(t.verdict(2) != OrionProgressTracker.Verdict.CONTINUE)
    }

    @Test fun budgetExhaustionStopsTheRunEvenWithProgress() {
        val t = OrionProgressTracker().apply { beginIfNew("long job", budgetMs = 1000, now = 500L) }
        t.round(600)
        t.record("shell", JSONObject().put("c", "a"), "one", false, 600)
        t.round(1600)
        t.record("shell", JSONObject().put("c", "b"), "two", false, 1600)
        assertEquals(OrionProgressTracker.Verdict.STOP, t.verdict(1600))
    }

    @Test fun theStatusBlockIsAPictureNotAPile() {
        val t = tracker()
        t.round(1)
        t.record("shell", JSONObject().put("command", "ls"), "output", false, 1)
        val block = t.statusBlock(1)
        assertTrue(block.contains("WHERE I AM"))
        assertTrue(block.contains("WHAT CHANGED"))
        assertTrue(block.contains("ALREADY TRIED"))
        assertTrue(block.contains("VERDICT"))
        assertTrue(block.length < 900)
    }

    @Test fun aNewCommandResetsThePicture() {
        val t = tracker()
        t.round(1)
        t.record("shell", JSONObject().put("command", "ls"), "output", false, 1)
        t.beginIfNew("a completely different job", now = 2)
        assertEquals(0, t.rounds())
        assertEquals("a completely different job", t.objective())
    }
}
