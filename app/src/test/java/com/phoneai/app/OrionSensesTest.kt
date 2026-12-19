package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSensesTest {
    @Test fun darkStillNightMeansAsleep() {
        val s = OrionSenses.Snapshot(0, lux = 1f, moving = false, screenOn = false)
        assertTrue(OrionSenses.situation(s, 2).contains("asleep"))
        assertTrue(OrionSenses.situation(s, 14).contains("pocket"))
    }

    @Test fun loudAndMovingAreRead() {
        assertTrue(OrionSenses.situation(OrionSenses.Snapshot(0, sound = "loud"), 12).contains("loud"))
        assertTrue(OrionSenses.situation(OrionSenses.Snapshot(0, moving = true, screenOn = false), 12).contains("on the move"))
    }

    @Test fun describeNamesWhatWasSensed() {
        val d = OrionSenses.describe(OrionSenses.Snapshot(0, lux = 300f, moving = false, sound = "quiet", screenOn = true, app = "com.termux"), 12)
        assertTrue(d, d.contains("bright light") && d.contains("quiet surroundings") && d.contains("com.termux"))
        assertEquals("", OrionSenses.describe(OrionSenses.Snapshot(0), 12))
    }

    @Test fun levelWordsAndHeadlines() {
        assertEquals("quiet", OrionSenses.levelWord(120.0)); assertEquals("loud", OrionSenses.levelWord(6000.0))
        val lines = OrionWorldPulse.headlines("Latest headlines:\n1. Storm hits coast - BBC (2h)\n2. Tech stocks rise - Reuters (1h)\nnoise")
        assertEquals(listOf("Storm hits coast - BBC (2h)", "Tech stocks rise - Reuters (1h)"), lines)
    }
}
