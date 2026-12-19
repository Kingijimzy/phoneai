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

class OrionSandboxSelfExtendTest {
    @Test fun aCompoundCdIsAScriptNotADirectoryChange() {
        assertTrue(ShellRunner.isPlainCd("cd /workspace/x"))
        assertTrue(ShellRunner.isPlainCd("cd"))
        assertFalse(ShellRunner.isPlainCd("cd /a 2>/dev/null || cd /b; echo ok"))
        assertFalse(ShellRunner.isPlainCd("cd /a && ls"))
        assertFalse(ShellRunner.isPlainCd("cd \$(pwd)/x"))
        assertFalse(ShellRunner.isPlainCd("ls"))
    }

    @Test fun everyLimitIsAKnobHeCanExtend() {
        val keys = OrionPolicy.KNOBS.map { it.key }.toSet()
        listOf("max_rounds", "idle_budget_minutes", "hard_ceiling_factor", "parallel_calls", "max_jobs", "max_intents", "command_timeout_minutes")
            .forEach { assertTrue("missing knob $it", it in keys) }
        assertEquals(10_000_000.0, OrionPolicy.clamp("max_rounds", 1e12)!!, 0.0)
        assertEquals(1440.0, OrionPolicy.clamp("command_timeout_minutes", 99999.0)!!, 0.0)
    }

    @Test fun aLongerTimeoutFloorRaisesBothTheCommandAndTheProcessCeiling() {
        val before = ShellExecutionRouting.commandTimeoutMs("python3 --version")
        try {
            ShellExecutionRouting.timeoutFloorMs = 3_600_000L
            LinuxRuntimePolicy.maxProcessTimeoutMs = 3_600_000L
            assertEquals(3_600_000L, ShellExecutionRouting.commandTimeoutMs("python3 --version"))
            assertEquals(3_600_000L, LinuxRuntimePolicy.normalizeProcessTimeout(Long.MAX_VALUE))
        } finally {
            ShellExecutionRouting.timeoutFloorMs = 0L
            LinuxRuntimePolicy.maxProcessTimeoutMs = LinuxRuntimePolicy.MAX_PROCESS_TIMEOUT_MS
        }
        assertEquals(before, ShellExecutionRouting.commandTimeoutMs("python3 --version"))
    }

    @Test fun missingNumpyPointsAtABackgroundInstall() {
        val move = OrionBlockers.move("shell", "ModuleNotFoundError: No module named 'numpy'")!!
        assertTrue(move.contains("bg_job"))
        assertTrue(move.contains("python3-numpy"))
    }
}
