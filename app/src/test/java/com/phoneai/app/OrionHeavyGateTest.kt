package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionHeavyGateTest {
    @Test fun shellFamilyNeverPausesOnLowBattery() {
        listOf("shell", "dev_shell", "termux_command", "execute_system_op", "read_file").forEach { assertFalse(it, OrionMindState.isHeavy(it)) }
    }

    @Test fun realHeavyWorkStillWaits() {
        listOf("spawn_worker", "build_apk", "download_file", "git_clone", "render_video").forEach { assertTrue(it, OrionMindState.isHeavy(it)) }
    }
}
