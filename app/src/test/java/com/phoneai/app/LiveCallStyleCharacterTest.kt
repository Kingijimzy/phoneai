package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveCallStyleCharacterTest {
    @Test fun characterStyleIsKnown() {
        assertEquals("character", LiveCallStylePolicy.normalize("character"))
        assertEquals("orb", LiveCallStylePolicy.normalize("nonsense"))
    }
}
