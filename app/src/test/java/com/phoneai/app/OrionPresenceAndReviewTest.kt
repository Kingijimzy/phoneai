package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Presence must be stated honestly, and the values must be checkable rather than decorative.
 */
class OrionPresenceAndReviewTest {

    @Test fun attachedOnlyWhenTheServiceIsAlive() {
        assertEquals(OrionPresence.Tier.ATTACHED, OrionPresence.state(true, true, false).tier)
        assertEquals(OrionPresence.Tier.SCHEDULED, OrionPresence.state(true, false, true).tier)
        assertEquals(OrionPresence.Tier.ASLEEP, OrionPresence.state(true, false, false).tier)
        assertEquals(OrionPresence.Tier.ASLEEP, OrionPresence.state(false, true, true).tier)
    }

    @Test fun stockOpenerIsAVoiceFinding() {
        val findings = OrionValuesCheck.review(
            "hello", "Sure! Here is what I found in the logs: nothing unusual, all quiet today.", emptyList()
        )
        assertTrue(findings.any { it.principle == "VOICE" })
    }

    @Test fun askingPermissionAfterActingIsAnAgencyFinding() {
        val findings = OrionValuesCheck.review(
            "fix the build", "Fixed it and the build is green. Shall I push it now?", listOf("shell")
        )
        assertTrue(findings.any { it.principle == "AGENCY" })
    }

    @Test fun aCleanAnswerHasNoFindings() {
        val findings = OrionValuesCheck.review(
            "what is the battery", "Sixty one percent, charging.", listOf("battery")
        )
        assertFalse(findings.any { it.principle == "TRUTH" })
        assertTrue(findings.isEmpty())
    }

    @Test fun anUnbackedClaimIsATruthFinding() {
        val findings = OrionValuesCheck.review(
            "push it", "I pushed it and the release is published.", emptyList()
        )
        assertTrue(findings.any { it.principle == "TRUTH" })
    }

    @Test fun hudMapsRuntimePhasesAndNeverShowsUnknownAsSuccess() {
        assertEquals(OrionHudState.Phase.THINKING, OrionHudState.from("thinking", "Thinking").phase)
        assertEquals(OrionHudState.Phase.ACTING, OrionHudState.from("running a tool", "Acting").phase)
        assertEquals(OrionHudState.Phase.WAITING_APPROVAL, OrionHudState.from("waiting_approval", "Waiting").phase)
        assertEquals(OrionHudState.Phase.DONE, OrionHudState.from("done", "Done").phase)
        assertEquals(OrionHudState.Phase.FAILED, OrionHudState.from("failed", "Failed").phase)
        assertEquals(OrionHudState.Phase.IDLE, OrionHudState.from("", "").phase)
        // An unknown word is activity, not success.
        assertTrue(OrionHudState.from("teleporting", "?").phase != OrionHudState.Phase.DONE)
    }

    @Test fun hudElapsedLabelIsQuietUnderASecond() {
        assertEquals("", OrionHudState(OrionHudState.Phase.ACTING, "x", elapsedMs = 900).elapsedLabel())
        assertEquals("12s", OrionHudState(OrionHudState.Phase.ACTING, "x", elapsedMs = 12_000).elapsedLabel())
        assertEquals("2m 5s", OrionHudState(OrionHudState.Phase.ACTING, "x", elapsedMs = 125_000).elapsedLabel())
    }
}
