package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrionRouteMemoryTest {
    @Test fun compressGroupsRunsAndCapsLength() {
        assertEquals("dev_write×3 → dev_shell → show_file", OrionRouteMemory.compress(listOf("dev_write", "dev_write", "dev_write", "dev_shell", "show_file")))
        val long = OrionRouteMemory.compress(listOf("a", "b", "c", "d", "e", "f", "g", "h"))
        assertTrue(long.endsWith("→ …"))
    }

    @Test fun workedMeansEndedWellWithMostStepsFine() {
        assertTrue(OrionRouteMemory.worked(6, 2, false))
        assertFalse(OrionRouteMemory.worked(6, 4, false))
        assertFalse(OrionRouteMemory.worked(3, 0, true))
        assertFalse(OrionRouteMemory.worked(0, 0, false))
    }

    @Test fun dirOfFindsTheProjectFolderFromFileOrFolder() {
        assertEquals("/sdcard/x/site", OrionRouteMemory.dirOf(JSONObject("""{"path":"/sdcard/x/site/index.html"}""")))
        assertEquals("/sdcard/x/site", OrionRouteMemory.dirOf(JSONObject("""{"dir":"/sdcard/x/site"}""")))
        assertEquals("", OrionRouteMemory.dirOf(JSONObject("""{"filename":"a.txt"}""")))
    }

    @Test fun formatShowsRealOutcomesAndIsEmptyWithoutHistory() {
        assertEquals("", OrionRouteMemory.format(emptyList()))
        val s = OrionRouteMemory.format(listOf(
            OrionRouteMemory.Route("build a car site", "dev_write×6 → show_file", 7, 1, true, "/sdcard/Download/Orion/car-site", 1),
            OrionRouteMemory.Route("fix the login", "dev_shell×5", 5, 4, false, "", 2)))
        assertTrue(s.contains("worked") && s.contains("did not finish") && s.contains("/sdcard/Download/Orion/car-site"))
    }
}
