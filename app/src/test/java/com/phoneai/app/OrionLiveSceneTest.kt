package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionLiveSceneTest {
    private fun step(tool: String, args: String = "", output: String = "") =
        OrionRunLog.Step(1L, tool, tool, "", null, 0L, args = args, output = output)

    @Test fun searchShowsQueryAndSourceDomains() {
        val s = OrionLiveScene.of(step("web_search", "{\"query\":\"eurusd spreads\"}", "see https://www.example.com/a and https://b.org/x"))
        assertEquals(OrionLiveScene.Kind.SEARCH, s.kind)
        assertEquals(listOf("eurusd spreads", "example.com", "b.org"), s.chips)
    }

    @Test fun fileStepShowsFileName() {
        val s = OrionLiveScene.of(step("workspace_write", "{\"path\":\"/workspace/a/report.md\"}"))
        assertEquals(OrionLiveScene.Kind.FILES, s.kind)
        assertEquals(listOf("report.md"), s.chips)
    }

    @Test fun unknownToolFallsBackToWorking() {
        assertEquals(OrionLiveScene.Kind.THINK, OrionLiveScene.of(step("zzz")).kind)
    }
}
