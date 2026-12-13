package com.phoneai.app

import java.io.File
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class OrionLiveFramesTest {
    private fun dir() = java.nio.file.Files.createTempDirectory("ws").toFile()

    @Test fun liveFileWinsOverOtherImages() {
        val ws = dir()
        File(ws, "shot.png").writeBytes(byteArrayOf(1))
        OrionLiveFrames.publish(ws, byteArrayOf(1, 2))
        assertEquals("frame.jpg", OrionLiveFrames.newest(ws)?.name)
    }

    @Test fun staleFramesAreIgnored() {
        val ws = dir()
        OrionLiveFrames.publish(ws, byteArrayOf(1))
        assertNull(OrionLiveFrames.newest(ws, now = System.currentTimeMillis() + 60_000))
    }

    @Test fun fallsBackToNewestFreshImage() {
        val ws = dir()
        File(ws, "sub").mkdirs()
        File(ws, "a.png").apply { writeBytes(byteArrayOf(1)); setLastModified(System.currentTimeMillis() - 5000) }
        File(ws, "sub/b.jpg").apply { writeBytes(byteArrayOf(1)); setLastModified(System.currentTimeMillis() - 1000) }
        assertEquals("b.jpg", OrionLiveFrames.newest(ws)?.name)
    }

    @Test fun helperIsWritten() {
        val ws = dir()
        OrionLiveFrames.ensureHelper(ws)
        org.junit.Assert.assertTrue(File(ws, "orion_live.py").readText().contains("def watch"))
    }
}
