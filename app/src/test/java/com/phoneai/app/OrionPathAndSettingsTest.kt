package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionPathAndSettingsTest {
    private val ws = "/data/user/0/com.phoneai.app/files/orion-python/workspace"
    private val dirs = listOf("/data/user/0/com.phoneai.app", "/data/data/com.phoneai.app")

    @Test fun guestFallbackChainUsesGuestPaths() {
        val cmd = "cd $ws/trading-system 2>/dev/null || cd /data/user/0/com.phoneai.app/files/orion-py && ls /storage/emulated/0/Download/Orion"
        val out = ShellPathMap.toGuest(cmd, ws, dirs)
        assertEquals("cd /workspace/trading-system 2>/dev/null || cd /android-app/files/orion-py && ls /sdcard/Download/Orion", out)
    }

    @Test fun androidShellGetsTheRealWorkspace() {
        assertEquals("cd $ws/trading-system || true", ShellPathMap.toHost("cd /workspace/trading-system || true", ws))
        assertEquals("ls '$ws'", ShellPathMap.toHost("ls '/workspace'", ws))
    }

    @Test fun similarLookingPathsAreLeftAlone() {
        assertEquals("cd /workspaces/a /my/workspace /workspace2", ShellPathMap.toHost("cd /workspaces/a /my/workspace /workspace2", ws))
        assertEquals("ls /storage/emulated/01", ShellPathMap.toGuest("ls /storage/emulated/01", ws, dirs))
    }

    @Test fun dockStaysOnScreen() {
        val (x, y) = OrionLiveFloatPolicy.clampOffset(500f, 500f, 1080f, 2400f, 600f, 400f, 36f)
        assertEquals(0f, x, 0f); assertEquals(0f, y, 0f)
        val (x2, y2) = OrionLiveFloatPolicy.clampOffset(-9000f, -9000f, 1080f, 2400f, 600f, 400f, 36f)
        assertEquals(-(1080f - 600f - 72f), x2, 0.01f)
        assertEquals(-(2400f - 400f - 72f), y2, 0.01f)
        val (x3, _) = OrionLiveFloatPolicy.clampOffset(-50f, 0f, 500f, 900f, 700f, 100f, 36f)
        assertEquals(0f, x3, 0f)
    }

    @Test fun settingsHeIsAllowedToChangeAreOnlyOperatingToggles() {
        assertNotNull(OrionAppSettings.find("auto-switch"))
        assertNull(OrionAppSettings.find("trading_read_only"))
        assertNull(OrionAppSettings.find("allow_paid_providers"))
        assertNull(OrionAppSettings.find("deriv_real_ok"))
        assertEquals(true, OrionAppSettings.parse("ON"))
        assertEquals(false, OrionAppSettings.parse("off"))
        assertNull(OrionAppSettings.parse("maybe"))
        assertTrue(OrionAppSettings.SETTINGS.none { it.pref.contains("trad") || it.pref.contains("paid") || it.pref.contains("deriv") })
        assertFalse(OrionAppSettings.SETTINGS.isEmpty())
    }
}
