package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionBuildCraftTest {
    @Test fun recognisesBuildRequests() {
        assertTrue(OrionBuildCraft.isBuildRequest("build me a landing page for my gym"))
        assertTrue(OrionBuildCraft.isBuildRequest("Create a trading dashboard app with charts"))
        assertTrue(OrionBuildCraft.block("design a mobile game ui").contains("BUILD CRAFT"))
    }

    @Test fun leavesOrdinaryChatAlone() {
        assertFalse(OrionBuildCraft.isBuildRequest("what time is it"))
        assertFalse(OrionBuildCraft.isBuildRequest("how do I build muscle"))
        assertTrue(OrionBuildCraft.block(null).isEmpty())
    }
}

class OrionBuildCraftDesignTest {
    @Test fun visualBuildsGetDesignCraft() {
        val b = OrionBuildCraft.block("build me a crypto wallet app")
        assertTrue(b.contains("BUILD CRAFT")); assertTrue(b.contains("DESIGN CRAFT"))
    }
    @Test fun nonVisualBuildsSkipDesign() {
        val b = OrionBuildCraft.block("write a python script that renames files")
        assertTrue(b.contains("BUILD CRAFT")); assertFalse(b.contains("DESIGN CRAFT"))
    }
}
