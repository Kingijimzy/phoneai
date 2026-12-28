package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OrionMindStateTest {
    private val fine = OrionMindState.Body(80, false, 0, 0L)

    @Before fun fresh() = OrionMindState.resetForTest()

    @Test fun failureRateNeedsEnoughSamples() {
        assertEquals(0, OrionMindState.failRate(listOf(true, true, true)))
        assertEquals(50, OrionMindState.failRate(listOf(true, false, true, false)))
    }

    @Test fun strainedMindGetsSixRoundsThenMustCheckpoint() {
        repeat(6) { OrionMindState.onToolOutcome("t$it", true) }
        val s = OrionMindState.snapshot(fine, 0, false)
        assertTrue(s.strained)
        assertEquals(OrionMindState.STRAIN_CAP, OrionMindState.roundCapFor(s.strained))
        assertEquals(Int.MAX_VALUE, OrionMindState.roundCapFor(false))
    }

    @Test fun healthyRunIsNotCapped() {
        repeat(8) { OrionMindState.onToolOutcome("ok", false) }
        assertFalse(OrionMindState.snapshot(fine, 0, false).strained)
    }

    @Test fun aToolThatKeepsFailingIsSetAsideThenForgiven() {
        val t0 = 1_000_000L
        repeat(OrionMindState.STRIKES) { OrionMindState.onToolOutcome("browser_open", true, t0) }
        assertNotNull(OrionMindState.blockReason("browser_open", null, t0 + 1000))
        assertNull(OrionMindState.blockReason("other_tool", null, t0 + 1000))
        assertNull(OrionMindState.blockReason("browser_open", null, t0 + OrionMindState.BLOCK_MS + 1))
    }

    @Test fun aSuccessClearsTheStrikes() {
        OrionMindState.onToolOutcome("x", true); OrionMindState.onToolOutcome("x", true); OrionMindState.onToolOutcome("x", false)
        OrionMindState.onToolOutcome("x", true)
        assertNull(OrionMindState.blockReason("x", null))
    }

    @Test fun heavyWorkPausesOnLowBatteryOrHeatButLightWorkDoesNot() {
        val low = OrionMindState.Body(10, false, 0, 0L)
        assertNotNull(OrionMindState.blockReason("spawn_worker", low))
        assertNull(OrionMindState.blockReason("termux_command", low))
        assertNull(OrionMindState.blockReason("shell", low))
        assertNull(OrionMindState.blockReason("read_file", low))
        assertNull(OrionMindState.blockReason("spawn_worker", OrionMindState.Body(10, true, 0, 0L)))
        assertNotNull(OrionMindState.blockReason("build_apk", OrionMindState.Body(90, false, 3, 0L)))
        assertNull(OrionMindState.blockReason("shell", OrionMindState.Body(90, false, 3, 0L)))
    }

    @Test fun drivePriorityIsSafetyCommitmentsSelfHealMaintenanceCuriosity() {
        val d = OrionMindState.Drive.values()
        assertEquals(d[0], OrionMindState.chooseDrive(true, 3, 5, 2, true))
        assertEquals(d[1], OrionMindState.chooseDrive(false, 1, 5, 2, true))
        assertEquals(d[2], OrionMindState.chooseDrive(false, 0, 2, 0, true))
        assertEquals(d[3], OrionMindState.chooseDrive(false, 0, 0, 0, true))
        assertEquals(d[4], OrionMindState.chooseDrive(false, 0, 0, 0, false))
    }

    @Test fun initiativeWaitsForTypingCallsFullscreenAndCooldown() {
        val c = OrionMindState.Drive.CURIOSITY
        val long = OrionMindState.COOLDOWN_MS + 1
        assertTrue(OrionMindState.mayInitiate(false, false, false, long, c, 0.9))
        assertFalse(OrionMindState.mayInitiate(true, false, false, long, c, 0.9))
        assertFalse(OrionMindState.mayInitiate(false, true, false, long, c, 0.9))
        assertFalse(OrionMindState.mayInitiate(false, false, true, long, c, 0.9))
        assertFalse(OrionMindState.mayInitiate(false, false, false, 1000, c, 0.9))
        assertFalse(OrionMindState.mayInitiate(false, false, false, long, c, 0.3))
        assertTrue(OrionMindState.mayInitiate(false, false, false, 1000, OrionMindState.Drive.COMMITMENTS, 0.3))
        assertFalse(OrionMindState.mayInitiate(false, false, false, long, OrionMindState.Drive.SAFETY, 0.9))
    }

    @Test fun effortFollowsDifficultyButNotWhenStrained() {
        assertEquals("high", OrionMindState.effortFor(3, false))
        assertEquals("low", OrionMindState.effortFor(0, false))
        assertEquals("medium", OrionMindState.effortFor(3, true))
    }

    @Test fun jsonCarriesTheStateAsFacts() {
        OrionMindState.onRunStart(60); OrionMindState.onRound(3)
        val j = OrionMindState.json(OrionMindState.snapshot(fine, 0, false))
        assertEquals(3, j.getInt("round")); assertEquals(60, j.getInt("max_rounds"))
        assertTrue(j.has("energy") && j.has("strain") && j.has("drive") && j.has("blocked_tools"))
    }

    @Test fun fullscreenIsGuessedFromOrientationAndAppKind() {
        assertTrue(OrionMindState.fullscreenGuess("com.google.android.youtube", false))
        assertTrue(OrionMindState.fullscreenGuess("com.some.app", true))
        assertFalse(OrionMindState.fullscreenGuess("com.whatsapp", false))
        assertFalse(OrionMindState.fullscreenGuess("com.phoneai.app", true))
    }

    @Test fun countersSurviveARestartThroughJson() {
        repeat(OrionMindState.STRIKES) { OrionMindState.onToolOutcome("flaky", true) }
        OrionMindState.onCorrection()
        val saved = OrionMindState.toStateJson()
        OrionMindState.resetForTest()
        assertNull(OrionMindState.blockReason("flaky", null))
        OrionMindState.loadStateJson(saved)
        assertNotNull(OrionMindState.blockReason("flaky", null))
        assertTrue(OrionMindState.receiptLines().contains("flaky:failed"))
    }

    @Test fun receiptsShowWhatActuallyRan() {
        OrionMindState.onToolOutcome("write_file", false)
        assertTrue(OrionMindState.hasReceipt("write_file"))
        assertFalse(OrionMindState.hasReceipt("install_app"))
    }

    @Test fun aMemoryReviewIsDueAfterTenTurnsUntilSomethingIsSaved() {
        repeat(OrionMindState.REVIEW_EVERY) { OrionMindState.onRunStart(60) }
        assertTrue(OrionMindState.reviewDue())
        OrionMindState.onToolOutcome("belief_form", false)
        assertFalse(OrionMindState.reviewDue())
    }

    @Test fun lowStoragePausesHeavyWorkAndSaysHowMuchIsLeft() {
        val tight = OrionMindState.Body(90, true, 0, 0L, 1.2)
        assertTrue(OrionMindState.lowStorage(tight))
        val why = OrionMindState.blockReason("download_file", tight)
        assertNotNull(why); assertTrue(why!!.contains("1.2 GB"))
        assertNull(OrionMindState.blockReason("read_file", tight)); assertNull(OrionMindState.blockReason("termux_command", tight))
        assertFalse(OrionMindState.lowStorage(OrionMindState.Body(90, true, 0, 0L, 30.0)))
        assertFalse(OrionMindState.lowStorage(OrionMindState.Body(90, true, 0, 0L, null)))
    }

    @Test fun theDigestIsBuiltFromWhatActuallyRan() {
        assertEquals("", OrionMindState.digest("x", 6))
        OrionMindState.onToolOutcome("termux_command", false); OrionMindState.onToolOutcome("termux_command", true); OrionMindState.onToolOutcome("write_file", false)
        val d = OrionMindState.digest("create our own port", 6)
        assertTrue(d.contains("Round 6")); assertTrue(d.contains("2 of 3")); assertTrue(d.contains("termux_command x2")); assertTrue(d.contains("create our own port"))
    }

    @Test fun aRunIsStrainedOnlyByItsOwnFailuresAndOnlyAfterFourRounds() {
        OrionMindState.onRunStart(60)
        repeat(12) { OrionMindState.onToolOutcome("t$it", true) }
        assertFalse(OrionMindState.runStrained(11))
        assertTrue(OrionMindState.runStrained(12))
        OrionMindState.onRunStart(60) // a new run does not inherit the last run's failures
        assertFalse(OrionMindState.runStrained(5))
    }

    @Test fun aHealthyRunIsNeverStopped() {
        OrionMindState.onRunStart(60)
        repeat(10) { OrionMindState.onToolOutcome("ok", false) }
        OrionMindState.onToolOutcome("odd", true)
        assertFalse(OrionMindState.runStrained(11))
    }

    @Test fun aBigProjectsEarlyFailuresDoNotStopIt() {
        OrionMindState.onRunStart(60)
        repeat(5) { OrionMindState.onToolOutcome("build", true) }
        repeat(8) { OrionMindState.onToolOutcome("fix", false) }
        assertFalse(OrionMindState.runStrained(13))
    }

    @Test fun hisCoreToolsAreNeverTakenAway() {
        repeat(20) { OrionMindState.onToolOutcome("shell", true) }
        assertNull(OrionMindState.blockReason("shell", null))
    }
}
