package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionVideoFramesTest {
    @Test fun framesAreEvenlySpacedAndInsideTheClip() {
        assertEquals(listOf(0L, 3333L, 6666L, 9999L), OrionVideoFrames.sampleTimesMs(10_000, 4))
        assertEquals(listOf(0L), OrionVideoFrames.sampleTimesMs(0, 4))
    }
}
