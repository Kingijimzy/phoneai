package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionExitReasonsTest {
    @Test fun faultsAreLabelledAndNormalEndsAreNot() {
        assertEquals("crashed (Java exception)", OrionExitReasons.label(4))
        assertEquals("killed for low memory", OrionExitReasons.label(3))
        assertEquals("stopped responding (ANR)", OrionExitReasons.label(6))
        assertNull(OrionExitReasons.label(1))   // exit self
        assertNull(OrionExitReasons.label(10))  // user requested
        assertNull(OrionExitReasons.label(11))  // user stopped
    }

    @Test fun onlyRecentFaultsAreReported() {
        val now = 1_000_000_000L
        val ends = listOf(
            OrionExitReasons.End("crashed (Java exception)", now - 3_600_000L, "NullPointerException in Foo"),
            OrionExitReasons.End("killed for low memory", now - 5 * 86_400_000L, "")
        )
        val out = OrionExitReasons.abnormal(ends, now)
        assertEquals(1, out.size)
        assertTrue(out[0].contains("1h ago") && out[0].contains("NullPointerException"))
    }

    @Test fun crashHeadlinePicksExceptionAndFirstAppFrame() {
        val report = "Orion crash report\nTime: x\n\njava.lang.IllegalStateException: boom\n\tat android.os.Foo.bar(Foo.java:1)\n\tat com.phoneai.app.Agent.run(Agent.kt:99)\n"
        val h = OrionExitReasons.crashHeadline(report)
        assertTrue(h.contains("IllegalStateException: boom"))
        assertTrue(h.contains("com.phoneai.app.Agent.run"))
    }

    @Test fun evidenceMentionsAbnormalEnds() {
        val t = OrionWatcherEvidence.build(true, true, "ready", "x", 1L, 100_000L, 0, emptyList(), emptyList(), emptyList(), emptyList(),
            listOf("ended 1h ago: crashed (Java exception)"))
        assertTrue(t.contains("app process ended 1h ago"))
    }
}
