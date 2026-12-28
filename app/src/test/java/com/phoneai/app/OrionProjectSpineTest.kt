package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionProjectSpineTest {
    private val s = OrionProjectSpine.create("Kit port", listOf("skeleton", "loader", "renderer", "launcher"), listOf("core.c", "loader.c"), listOf("Peanuts recompiler"), 0)

    @Test fun linesStripBulletsAndNumbers() {
        assertEquals(listOf("one", "two", "three"), OrionProjectSpine.lines("1. one\n- two\n* three\n\n"))
    }

    @Test fun aStageNeedsItsCheckAndAdvancesToTheNext() {
        assertTrue(OrionProjectSpine.finish(s, "skeleton", "", 1).second.contains("check"))
        val (after, msg) = OrionProjectSpine.finish(s, "loader", "ran nsp parser on a sample", 1)
        assertTrue(msg.contains("next: skeleton")); assertTrue(after.stages[1].done); assertFalse(after.stages[0].done)
        assertTrue(OrionProjectSpine.finish(s, "nothing like it", "x", 1).second.startsWith("no stage"))
    }

    @Test fun renderNamesNextStageReuseAndStopsWhenAllDone() {
        val r = OrionProjectSpine.render(s)
        assertTrue(r.contains("[next] skeleton")); assertTrue(r.contains("never call it from scratch")); assertTrue(r.contains("0 of 4"))
        var cur = s
        listOf("skeleton", "loader", "renderer", "launcher").forEach { cur = OrionProjectSpine.finish(cur, it, "checked", 2).first }
        assertTrue(OrionProjectSpine.render(cur).contains("report and stop"))
    }

    @Test fun progressAndFolderMatching() {
        assertEquals(0f, OrionProjectSpine.progress(s), 0f)
        assertEquals(0.25f, OrionProjectSpine.progress(OrionProjectSpine.finish(s, "skeleton", "ok", 1).first), 0.001f)
        assertEquals("orion-native", OrionProjectSpine.matchDir("Orion Native kit port", listOf("notes", "orion-native", "tmp")))
        assertEquals(null, OrionProjectSpine.matchDir("Tracker app", listOf("notes", "orion-native")))
    }
}
