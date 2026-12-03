package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionNetworkWaitTest {
    @Test fun onlineMeansNoWait() = assertEquals(0L, OrionNetworkWait.remainingWaitMs(true, 0))

    @Test fun offlineWaitsUpToTheCap() {
        assertEquals(OrionNetworkWait.MAX_WAIT_MS, OrionNetworkWait.remainingWaitMs(false, 0))
        assertEquals(0L, OrionNetworkWait.remainingWaitMs(false, OrionNetworkWait.MAX_WAIT_MS + 3_000))
    }

    @Test fun offlineBlamesTheConnection() {
        val t = OrionNetworkWait.explain(false, "deepseek: cannot connect (SocketException)")
        assertTrue(t.contains("no working internet") && t.contains("not Orion"))
    }

    @Test fun onlineButUnreachableBlamesTheRoute() {
        val t = OrionNetworkWait.explain(true, "deepseek: cannot connect. Tried 1 provider(s): deepseek")
        assertTrue(t.contains("internet is up") && t.contains("Only one provider"))
        assertFalse(OrionNetworkWait.explain(true, "x. Tried 3 provider(s)").contains("Only one provider"))
    }

    @Test fun emptyReplyIsNotBlamedOnTheNetwork() {
        val text = OrionNetworkWait.explain(true, "deepseek: selected model x returned an empty response; Auto-switch is off, so Orion kept the selected model.")
        org.junit.Assert.assertFalse(text.contains("could not be reached"))
        org.junit.Assert.assertTrue(text.contains("Auto-switch"))
    }
}

