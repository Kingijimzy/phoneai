package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionBuildStateTest {
    @Test fun namesAreMadeSafeForFiles() {
        assertEquals("zelda-engine-v2", OrionBuildState.safe("  Zelda Engine/v2 "))
        assertEquals("", OrionBuildState.safe("../.."))
        assertEquals(48, OrionBuildState.safe("a".repeat(100)).length)
    }
}
