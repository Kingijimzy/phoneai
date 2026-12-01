package com.phoneai.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionPreviewTest {
    @Test fun loopbackPortIsReadFromLocalUrlsOnly() {
        assertEquals(8080, OrionSiteServer.loopbackPort("http://127.0.0.1:8080/"))
        assertEquals(3000, OrionSiteServer.loopbackPort("http://localhost:3000/x"))
        assertEquals(80, OrionSiteServer.loopbackPort("http://localhost"))
        assertNull(OrionSiteServer.loopbackPort("https://example.com:8080/"))
        assertNull(OrionSiteServer.loopbackPort("not a url"))
    }

    @Test fun nothingListeningOnAClosedPort() {
        val port = java.net.ServerSocket(0).use { it.localPort }
        assertFalse(OrionSiteServer.listening(port, 200))
    }

    @Test fun openServerIsDetected() {
        java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use {
            assertTrue(OrionSiteServer.listening(it.localPort, 500))
        }
    }

    @Test fun onlyFoldersInsideAllowedRootsAreServable() {
        val root = java.nio.file.Files.createTempDirectory("t").toFile()
        val site = File(root, "site").apply { mkdirs() }
        val outside = java.nio.file.Files.createTempDirectory("t").toFile()
        assertTrue(OrionSiteServer.servable(site, listOf(root)))
        assertTrue(OrionSiteServer.servable(root, listOf(root)))
        assertFalse(OrionSiteServer.servable(outside, listOf(root)))
        assertFalse(OrionSiteServer.servable(File(root, "nope"), listOf(root)))
        assertFalse(OrionSiteServer.servable(File(site, "../../etc"), listOf(root)))
    }
}
