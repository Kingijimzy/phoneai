package com.phoneai.app

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrionSiteServerLocalTargetTest {
    private val ws = Files.createTempDirectory("ws").toFile().canonicalFile.also {
        java.io.File(it, "watch").mkdirs()
        java.io.File(it, "watch/index.html").writeText("<html></html>")
        java.io.File(it, "watch/app.js").writeText("1")
    }

    @Test fun workspacePathMapsToTheRealFolder() {
        val (dir, page) = OrionSiteServer.localTarget("/workspace/watch/index.html", ws)!!
        assertEquals(java.io.File(ws, "watch").path, dir.path)
        assertEquals("index.html", page)
    }

    @Test fun fileSchemeAndRelativePathsResolve() {
        assertEquals("app.js", OrionSiteServer.localTarget("file://" + ws.path + "/watch/app.js", ws)!!.second)
        assertEquals("index.html", OrionSiteServer.localTarget("watch/index.html", ws)!!.second)
    }

    @Test fun folderServesItsIndex() = assertEquals("", OrionSiteServer.localTarget("/workspace/watch", ws)!!.second)

    @Test fun webAddressesAndMissingFilesAreNotLocal() {
        assertNull(OrionSiteServer.localTarget("https://example.com/a", ws))
        assertNull(OrionSiteServer.localTarget("example.com/nothing", ws))
        assertNull(OrionSiteServer.localTarget("/workspace/missing.html", ws))
    }

    @Test fun pageUrlOmitsIndex() {
        assertEquals("http://127.0.0.1:1/", OrionSiteServer.pageUrl("http://127.0.0.1:1/", "index.html"))
        assertEquals("http://127.0.0.1:1/app.js", OrionSiteServer.pageUrl("http://127.0.0.1:1/", "app.js"))
    }
}
