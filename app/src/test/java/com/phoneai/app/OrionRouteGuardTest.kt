package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The guard must block a measured dead route on a repeat, and must not invent capability limits
 * anywhere else — the whole point is arithmetic over real outcomes, not suspicion.
 */
class OrionRouteGuardTest {

    private fun stat(ok: Int, fail: Int): OrionToolHealth.Stat = OrionToolHealth.Stat(ok, fail)

    @Test
    fun aMeasuredDeadRouteIsAllowedOneFreshAttempt() {
        val verdict = OrionRouteGuard.judge(OrionRouteLedger.Grade.UNRELIABLE, attempts = 0, substitutes = listOf("shell"))
        assertFalse("a past record must not veto a fresh try on a changed device", verdict.blocked)
    }

    @Test
    fun aSecondAttemptOnAMeasuredDeadRouteIsStillAllowed() {
        assertFalse(OrionRouteGuard.judge(OrionRouteLedger.Grade.UNRELIABLE, attempts = 1, substitutes = listOf("shell")).blocked)
        assertFalse(OrionRouteGuard.judge(OrionRouteLedger.Grade.UNRELIABLE, attempts = 2, substitutes = listOf("shell")).blocked)
    }

    @Test
    fun aBlindFourthRepeatIsRefusedWhenABetterRouteExists() {
        val verdict = OrionRouteGuard.judge(OrionRouteLedger.Grade.UNRELIABLE, attempts = 3, substitutes = listOf("shell"))
        assertTrue(verdict.blocked)
        assertTrue(verdict.message.contains("ROUTE GUARD"))
    }

    @Test
    fun theRefusalNamesWhatToUseInstead() {
        val verdict = OrionRouteGuard.judge(OrionRouteLedger.Grade.UNRELIABLE, 3, listOf("shell", "open_app"))
        assertTrue(verdict.message.contains("shell, open_app"))
    }

    @Test
    fun withNoSubstituteItNeverBlocksSoHeKeepsWorking() {
        val verdict = OrionRouteGuard.judge(OrionRouteLedger.Grade.UNRELIABLE, 9, emptyList())
        assertFalse(verdict.blocked)
    }

    @Test
    fun anUnprovenRouteIsNeverBlocked() {
        // Fewer than MIN_ATTEMPTS is not evidence against a route. Blocking here would be superstition.
        repeat(5) { n ->
            assertFalse(OrionRouteGuard.judge(OrionRouteLedger.Grade.UNPROVEN, n, emptyList()).blocked)
        }
    }

    @Test
    fun aMixedRouteIsNeverBlocked() {
        repeat(5) { n ->
            assertFalse(OrionRouteGuard.judge(OrionRouteLedger.Grade.MIXED, n, emptyList()).blocked)
        }
    }

    @Test
    fun aReliableRouteIsNeverBlocked() {
        repeat(5) { n ->
            assertFalse(OrionRouteGuard.judge(OrionRouteLedger.Grade.RELIABLE, n, emptyList()).blocked)
        }
    }

    @Test
    fun theOwnersCitedNumbersProduceAnUnreliableGrade() {
        // click_text 1 in 43 was the worst real route measured on the device.
        assertEquals(OrionRouteLedger.Grade.UNRELIABLE, OrionRouteLedger.grade(1, 42))
        // open_app 5 in 27 also lands as a bad bet.
        assertEquals(OrionRouteLedger.Grade.UNRELIABLE, OrionRouteLedger.grade(5, 22))
    }

    @Test
    fun substitutesComeFromMeasuredReliableRoutesOnlyAndExcludeTheGuardedOne() {
        val all = mapOf(
            "shell" to stat(9, 1),
            "open_app" to stat(1, 8),
            "click_text" to stat(1, 42)
        )
        val subs = OrionRouteGuard.substitutes(all, "click_text")
        assertEquals(listOf("shell"), subs)
    }

    @Test fun aRouteWhoseNewestCallSucceededIsLiveDespiteOldFailures() {
        val stat = OrionToolHealth.Stat(ok = 1, fail = 5, streak = 0, lastOkAt = 2_000, lastFailAt = 1_000)
        assertEquals(OrionRouteLedger.Grade.MIXED, OrionRouteGuard.currentGrade(OrionRouteLedger.Grade.UNRELIABLE, stat))
    }
    @Test fun aRouteStillFailingStaysGuarded() {
        val stat = OrionToolHealth.Stat(ok = 1, fail = 5, streak = 2, lastOkAt = 1_000, lastFailAt = 2_000)
        assertEquals(OrionRouteLedger.Grade.UNRELIABLE, OrionRouteGuard.currentGrade(OrionRouteLedger.Grade.UNRELIABLE, stat))
    }
}
