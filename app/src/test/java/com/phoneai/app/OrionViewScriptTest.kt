package com.phoneai.app

import org.junit.Assert.assertTrue
import org.junit.Test

class OrionViewScriptTest {
    @Test fun workspaceListingPrunesHeavyDirs() {
        val s = OrionDevspace.viewScript("demo")!!
        for (d in listOf(".git", "node_modules", ".venv*", "__pycache__", ".gradle", "build")) {
            assertTrue("missing prune of $d", s.contains(d))
        }
        assertTrue(s.contains("-prune"))
    }
}
