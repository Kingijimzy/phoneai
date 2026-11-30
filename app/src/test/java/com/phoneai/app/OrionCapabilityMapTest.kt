package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionCapabilityMapTest {
    @Test fun emptyWhenNothingRegistered() = assertEquals("", OrionCapabilityMap.format(emptyMap()))

    @Test fun listsFamiliesWithCountsAndSamples() {
        val s = OrionCapabilityMap.format(mapOf(
            "BROWSER" to listOf("browser_click", "open_url"),
            "TRADING_READONLY" to listOf("a", "b", "c", "d", "e", "f", "g")
        ))
        assertTrue(s.contains("- browser (2): browser_click, open_url"))
        assertTrue(s.contains("- trading readonly (7): a, b, c, d, e, +2 more"))
        assertTrue(s.contains("capability_load"))
    }
}
