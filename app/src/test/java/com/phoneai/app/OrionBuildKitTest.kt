package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrionBuildKitTest {
    @Test fun listsAndFetchesPresets() {
        assertTrue(OrionBuildKit.run(JSONObject().put("action", "list")).contains("ledger"))
        val g = OrionBuildKit.run(JSONObject().put("action", "design_system").put("name", "Ledger"))
        assertTrue(g.contains("--bg:")); assertTrue(g.contains("Signature"))
        assertTrue(OrionBuildKit.run(JSONObject().put("action", "design_system").put("name", "nope")).startsWith("error"))
    }
    @Test fun scriptIsComplete() {
        val s = OrionBuildKit.run(JSONObject().put("action", "ui_check_script"))
        assertTrue(s.contains("sync_playwright")); assertTrue(s.contains("overlap")); assertTrue(s.contains("1280"))
    }
    @Test fun everyPresetHasTokens() {
        OrionBuildKit.presets.forEach { assertTrue(it.id, it.tokens.contains("--bg:") && it.tokens.contains("--accent")) }
        assertTrue(ToolRegistry.all.any { it.name == "build_kit" })
    }
}

class OrionBuildKitStacksTest {
    @Test fun stacksNameRealChoices() {
        val s = OrionBuildKit.run(JSONObject().put("action", "stacks"))
        assertTrue(s.contains("Tailwind")); assertTrue(s.contains("Jetpack Compose")); assertTrue(s.contains("FastAPI")); assertTrue(s.contains("RESOURCES"))
    }
}

class OrionBuildKitPerfTest {
    @Test fun perfChecklistCoversTheBasics() {
        val s = OrionBuildKit.run(JSONObject().put("action", "perf"))
        assertTrue(s.contains("setPixelRatio")); assertTrue(s.contains("VPS")); assertTrue(s.contains("kill the process")); assertTrue(s.contains("thermal"))
        assertTrue(OrionBuildCraft.block("build a 3d game").contains("build_kit perf"))
    }
}

class OrionBuildKitReferenceTest {
    @Test fun referenceCheckGivesTheLoopAndTheScript() {
        val s = OrionBuildKit.run(JSONObject().put("action", "reference_check"))
        assertTrue(s.contains("REFERENCE LOOP")); assertTrue(s.contains("layout_similarity")); assertTrue(s.contains("sys.argv"))
    }
}
