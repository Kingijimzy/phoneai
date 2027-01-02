package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionStreamPaceTest {
    @Test fun longRepliesRedrawLessOften() {
        assertEquals(90L, OrionStreamPace.delayMs(0))
        assertEquals(190L, OrionStreamPace.delayMs(4_000))
        assertEquals(400L, OrionStreamPace.delayMs(100_000))
    }
}
