package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSpeedRouteTest {
    @Test fun theRouteAndTheModelAreSplitFromTheProviderLabel() {
        assertEquals("NVIDIA", OrionLiveMetrics.routeOf("NVIDIA / deepseek-ai/deepseek-v4.1-flash"))
        assertEquals("deepseek-v4.1-flash", OrionLiveMetrics.modelOf("NVIDIA / deepseek-ai/deepseek-v4.1-flash"))
        assertEquals("", OrionLiveMetrics.routeOf("deepseek-v4-pro"))
        assertEquals("deepseek-v4-pro", OrionLiveMetrics.modelOf("deepseek-v4-pro"))
    }

    @Test fun theChipsNameTheRouteBeforeTheModel() {
        val s = OrionLiveMetrics.Snapshot(active = false, startedAt = 1_000, firstWordAt = 3_000, lastWordAt = 5_000, chars = 400,
            model = "NVIDIA / deepseek-ai/deepseek-v4.1-flash", endedAt = 5_000)
        val chips = OrionLiveMetrics.chips(s, 6_000)
        assertTrue(chips.indexOf("NVIDIA") in 0 until chips.indexOf("deepseek-v4.1-flash"))
    }

    @Test fun theSpeedReportShowsRoutesFallbacksAndRequestSize() {
        OrionSpeedTrace.clearForTest()
        OrionSpeedTrace.begin(1_000)
        OrionSpeedTrace.notePrompt(40_000, "NVIDIA", true)
        OrionSpeedTrace.mark("token", 16_000)
        OrionSpeedTrace.end("NVIDIA / deepseek-v4.1-flash", 20_000)
        val r = OrionSpeedTrace.report()
        assertTrue(r.contains("NVIDIA (fallback) 1x"))
        assertTrue(r.contains("request size: median 40000 chars (about 10000 tokens)"))
        OrionSpeedTrace.clearForTest()
    }
}
