package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionToolHealthTest {
    private val now = 1_000_000_000L
    private fun fail(s: OrionToolHealth.Stat, at: Long = now, cause: String = "permission") =
        OrionToolHealth.fold(s, true, cause, "error: 401 bad credentials", at)
    private fun ok(s: OrionToolHealth.Stat, at: Long = now) = OrionToolHealth.fold(s, false, "", "", at)

    @Test fun twoFailuresInARowMarkARouteDown() {
        var s = OrionToolHealth.Stat()
        s = fail(s)
        assertTrue(OrionToolHealth.blocked(mapOf("github_account_read" to s), now).isEmpty())
        s = fail(s)
        val b = OrionToolHealth.blocked(mapOf("github_account_read" to s), now)
        assertEquals("github_account_read", b.single().first)
    }

    @Test fun oneSuccessClearsIt() {
        var s = fail(fail(OrionToolHealth.Stat()))
        s = ok(s)
        assertEquals(0, s.streak)
        assertTrue(OrionToolHealth.blocked(mapOf("t" to s), now).isEmpty())
    }

    @Test fun oldFailuresStopCounting() {
        val s = fail(fail(OrionToolHealth.Stat(), at = now - 7 * 3_600_000L), at = now - 7 * 3_600_000L)
        assertTrue(OrionToolHealth.blocked(mapOf("t" to s), now).isEmpty())
    }

    @Test fun provenNeedsRepeatedRecentSuccess() {
        var s = ok(OrionToolHealth.Stat(), now - 60_000)
        assertTrue(OrionToolHealth.proven(mapOf("web" to s), now).isEmpty())
        s = ok(s, now - 30_000)
        assertEquals("web", OrionToolHealth.proven(mapOf("web" to s), now).single().first)
    }

    @Test fun textNamesCauseAndStaysEvidence() {
        val down = fail(fail(OrionToolHealth.Stat()))
        val good = ok(ok(OrionToolHealth.Stat(), now - 120_000), now - 60_000)
        val t = OrionToolHealth.text(mapOf("github_account_read" to down, "live_web_search" to good), now)
        assertTrue(t.startsWith(OrionToolHealth.HEADER))
        assertTrue(t.contains("DOWN github_account_read: 2 failures in a row"))
        assertTrue(t.contains("cause permission"))
        assertTrue(t.contains("PROVEN working: live_web_search"))
        assertFalse(t.lowercase().contains("you must"))
    }

    @Test fun emptyWhenNothingIsKnown() = assertEquals("", OrionToolHealth.text(emptyMap(), now))

    @Test fun priorityKeepsItNearTheTop() =
        assertTrue(ContextWindowBudget.priority(OrionToolHealth.HEADER + "\n- x") >= 97)
}
