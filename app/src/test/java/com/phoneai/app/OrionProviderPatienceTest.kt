package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketException
import java.net.UnknownHostException

class OrionProviderPatienceTest {
    @Test fun busySlowAndRateLimitedAreWorthWaitingFor() {
        listOf(
            "harbor: the provider is busy or overloaded and dropped the connection (SocketException). Your internet is fine.",
            "x: the provider is slow or busy and gave no answer in time. Your internet is fine.",
            "x: error 503 service unavailable",
            "x: rate limit reached (429)"
        ).forEach { assertTrue(it, OrionProviderPatience.isBusyFailure(it)) }
    }

    @Test fun lastingFailuresAreNeverWaitedOn() {
        listOf(
            "x: key rejected (401). Save a new key.",
            "x: out of credit (402).",
            "x: cannot connect (SocketException). The phone has no working internet right now."
        ).forEach { assertFalse(it, OrionProviderPatience.isBusyFailure(it)) }
    }

    @Test fun waitsGrowThenStopWithinTheBudget() {
        var waited = 0L
        var round = 0
        val pauses = ArrayList<Long>()
        while (true) {
            val d = OrionProviderPatience.delayMs(round, waited)
            if (d == 0L) break
            pauses.add(d); waited += d; round++
        }
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 30_000L, 45_000L), pauses)
        assertTrue(waited <= OrionProviderPatience.MAX_TOTAL_MS)
    }

    @Test fun failureKindsSeparateBusyFromOfflineAndUnresolvable() {
        assertEquals(OrionProviderFailure.Kind.BUSY, OrionProviderFailure.classify(SocketException("Connection reset"), true))
        assertEquals(OrionProviderFailure.Kind.OFFLINE, OrionProviderFailure.classify(SocketException("x"), false))
        assertEquals(OrionProviderFailure.Kind.UNREACHABLE, OrionProviderFailure.classify(UnknownHostException("h"), true))
        assertEquals(503, OrionProviderFailure.status(OrionProviderFailure.Kind.BUSY))
        assertTrue(OrionProviderPatience.isBusyFailure(OrionProviderFailure.message("p", SocketException("reset"), OrionProviderFailure.Kind.BUSY)))
    }
}
