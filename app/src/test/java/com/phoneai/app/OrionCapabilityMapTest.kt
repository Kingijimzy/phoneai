package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCapabilityMapTest {
    private fun inputs(peers: List<String> = emptyList()) = OrionCapabilityMap.Inputs(
        listOf("browser_open", "browser_click", "mcp_call", "shell_run"), 2, 1, peers, 3, "", null)

    @Test fun familiesAreGroupedBiggestFirst() {
        assertEquals(listOf("browser" to 2, "mcp" to 1, "shell" to 1), OrionCapabilityMap.families(inputs().toolNames))
    }

    @Test fun mapStatesWhatIsRunningAndLinked() {
        val t = OrionCapabilityMap.render(inputs(listOf("laptop")))
        assertTrue(t.contains("4 registered"))
        assertTrue(t.contains("2 worker(s), 1 background job(s)"))
        assertTrue(t.contains("laptop"))
        assertTrue(t.contains("Learned skills: 3"))
    }

    @Test fun noPeersSaysSo() = assertTrue(OrionCapabilityMap.render(inputs()).contains("none paired"))

    @Test fun mapDeclaresItselfGroundTruth() = assertTrue(OrionCapabilityMap.render(inputs()).contains("trust this map"))
}
