package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionImageCardTest {
    @Test fun aTallScreenshotKeepsItsAspectRatio() {
        val (w, h) = orionFitSize(1080, 2400, 220f, 300f)
        assertEquals(300f, h, 0.01f)
        assertEquals(1080f / 2400f, w / h, 0.001f)
        assertTrue(w < 220f)
    }

    @Test fun aWideImageIsLimitedByWidth() {
        val (w, h) = orionFitSize(2000, 1000, 240f, 320f)
        assertEquals(240f, w, 0.01f)
        assertEquals(120f, h, 0.01f)
    }

    @Test fun smallImagesAreNotUpscaled() {
        val (w, h) = orionFitSize(100, 80, 240f, 320f)
        assertEquals(100f, w, 0.01f)
        assertEquals(80f, h, 0.01f)
    }

    @Test fun unknownSizeFallsBackToTheBox() = assertEquals(240f to 320f, orionFitSize(0, 0, 240f, 320f))

    @Test fun sampleSizeKeepsTheLongestEdgeUnderTheLimit() {
        assertEquals(1, orionSampleFor(800, 600, 1400))
        assertEquals(2, orionSampleFor(2400, 1080, 1400))
        assertEquals(4, orionSampleFor(5000, 3000, 1400))
    }
}
