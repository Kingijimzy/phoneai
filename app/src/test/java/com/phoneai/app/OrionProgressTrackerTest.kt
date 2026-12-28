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
        repeat(OrionProgressTracker.NO_PROGRESS_STOP - OrionProgressTracker.NO_PROGRESS_WARN) {
            now += 1000
            t.round(now)
            t.record("shell", JSONObject().put("command", "ls"), "same output", failed = false, now = now)
        }
        // A stall is Orion's call first: a checkpoint, then one extension, and only a second stall ends the run.
        assertEquals(OrionProgressTracker.Verdict.CHECKPOINT, t.verdict(now))
        t.takeCheckpoint(now)
        repeat(OrionProgressTracker.NO_PROGRESS_STOP) {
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

    @Test fun aStalledRunStopsWhenTheIdleAllowanceIsSpent() {
        val t = OrionProgressTracker().apply { beginIfNew("long job", budgetMs = 1000, now = 500L) }
        t.round(600)
        t.record("shell", JSONObject().put("c", "a"), "one", false, 600)
        assertEquals(OrionProgressTracker.Verdict.CONTINUE, t.verdict(1500))
        assertEquals(OrionProgressTracker.Verdict.CHECKPOINT, t.verdict(1700))
        t.takeCheckpoint(1700)
        assertEquals(OrionProgressTracker.Verdict.CONTINUE, t.verdict(2600))
        assertEquals(OrionProgressTracker.Verdict.STOP, t.verdict(2700))
    }

    @Test fun aSlowButProducingRunIsNeverCutOffEarly() {
        val t = OrionProgressTracker().apply { beginIfNew("slow model job", budgetMs = 1000, now = 0L) }
        var now = 0L
        repeat(3) { i ->
            now += 900 // each step is slow, but each one changes something
            t.round(now)
            t.record("shell", JSONObject().put("c", "step$i"), "result $i", false, now)
        }
        assertTrue("elapsed ${now} exceeds the idle allowance but progress continues", now > 1000)
        assertEquals(OrionProgressTracker.Verdict.CONTINUE, t.verdict(now))
    }

    @Test fun theHardCeilingStillEndsARunThatNeverStops() {
        val t = OrionProgressTracker().apply { beginIfNew("endless job", budgetMs = 1000, now = 0L) }
        var now = 0L
        var i = 0
        while (now < 1000L * OrionProgressTracker.HARD_CEILING_FACTOR + 500) {
            now += 900
            t.round(now)
            t.record("shell", JSONObject().put("c", "s${i++}"), "r$i", false, now)
        }
        assertEquals(OrionProgressTracker.Verdict.STOP, t.verdict(now))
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

    @Test fun aLongTaskThatKeepsProducingIsNotCutAtSixtyRounds() {
        val t = OrionProgressTracker()
        t.beginIfNew("fix everything", now = 0)
        for (i in 1..100) { t.round(i * 1_000L); t.record("shell", JSONObject().put("c", "step$i"), "result $i", false, i * 1_000L) }
        assertEquals(OrionProgressTracker.Verdict.CONTINUE, t.verdict(101_000L))
    }
    @Test fun theStopInstructionNamesTheRealReason() {
        val t = OrionProgressTracker()
        t.beginIfNew("x", now = 0)
        val first = OrionProgressTracker.INTERACTIVE_BUDGET_MS + 1
        assertEquals(OrionProgressTracker.Verdict.CHECKPOINT, t.verdict(first))
        assertTrue(t.checkpointPrompt(first).contains("This is your call"))
        t.takeCheckpoint(first)
        val now = first + OrionProgressTracker.INTERACTIVE_BUDGET_MS + 1
        assertEquals(OrionProgressTracker.Verdict.STOP, t.verdict(now))
        assertTrue(t.stopInstruction(now).contains("nothing new happened"))
    }
}
