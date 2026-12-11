package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionClaimCheckTest {
    @Test fun bannerClaimYieldsThePort() =
        assertEquals(listOf(8099), OrionClaimCheck.claimedPorts("ORION SELF running on http://127.0.0.1:8099"))

    @Test fun portWithoutAClaimIsIgnored() =
        assertTrue(OrionClaimCheck.claimedPorts("connecting to 127.0.0.1:8099 failed").isEmpty())

    @Test fun lowPortsAreIgnored() = assertTrue(OrionClaimCheck.claimedPorts("server running on port 80").isEmpty())

    @Test fun deadPortGetsAWarning() {
        val v = OrionClaimCheck.verdict(mapOf(8099 to false))
        assertTrue(v.contains("does NOT answer") && v.contains("bg_job"))
    }

    @Test fun livePortIsConfirmed() = assertTrue(OrionClaimCheck.verdict(mapOf(8099 to true)).contains("answers"))
}
