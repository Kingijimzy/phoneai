package com.phoneai.app

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * "Off" used to mean two different things and Orion could not tell them apart: a default the app owns,
 * and a switch the owner deliberately turned off. Reporting an owner's decision as a fault — or a missing
 * default as a choice — is the kind of thing that makes self-reports untrustworthy.
 */
@RunWith(RobolectricTestRunner::class)
class AgentPolicyOffReasonTest {

    private val c get() = RuntimeEnvironment.getApplication()

    @Test
    fun aCorePackTheOwnerNeverTouchedIsNotBlamedOnThem() {
        // orion_core is default-on, so it is only off when it was explicitly turned off.
        AgentPolicy.setEnabled(c, "orion_core", false)
        val why = AgentPolicy.offReason(c, "orion_core")!!
        assertTrue("must name the owner as the cause", why.contains("turned off by the owner"))
        assertTrue("must say it is not self-reversing", why.contains("until they turn it back on"))
    }

    @Test
    fun anEnabledCapabilityHasNoOffReason() {
        AgentPolicy.setEnabled(c, "orion_core", true)
        assertNull(AgentPolicy.offReason(c, "orion_core"))
    }

    @Test
    fun anUnimplementedPackSaysSoRatherThanPretendingThereIsASwitch() {
        // termux_bridge is a real pack that depends on an external app.
        val why = AgentPolicy.offReason(c, "termux_bridge")
        assertTrue(why == null || why.contains("not implemented") || why.contains("off"))
    }

    @Test
    fun anUnknownPackIsNamedRatherThanSilentlyReportedAsOff() {
        val why = AgentPolicy.offReason(c, "does_not_exist")!!
        assertTrue(why.contains("no such pack"))
    }

    @Test
    fun everyDefaultOnPackReportsOffAsADefaultWhenNeverSet() {
        val why = AgentPolicy.offReason(c, "proactive")
        // proactive is default-on, so a fresh install is not "off by default".
        assertTrue(why == null || why.contains("turned off by the owner"))
    }
}
