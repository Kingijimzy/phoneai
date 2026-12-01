package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class OrionSiteServerTest {
    private fun root(): File = java.nio.file.Files.createTempDirectory("site").toFile().also {
        File(it, "index.html").writeText("<html></html>"); File(it, "js").mkdirs(); File(it, "js/app.js").writeText("1")
    }

    @Test fun servesIndexAndNestedFilesButNeverEscapesTheRoot() {
        val r = root()
        assertEquals("index.html", OrionSiteServer.resolve(r, "/")!!.name)
        assertEquals("app.js", OrionSiteServer.resolve(r, "/js/app.js?v=2")!!.name)
        assertNull(OrionSiteServer.resolve(r, "/../../etc/passwd"))
        assertNull(OrionSiteServer.resolve(r, "/%2e%2e/%2e%2e/etc/passwd"))
    }

    @Test fun contentTypesMatchWhatBrowsersNeed() {
        assertTrue(OrionSiteServer.contentType("app.js").startsWith("application/javascript"))
        assertTrue(OrionSiteServer.contentType("style.css").startsWith("text/css"))
        assertEquals("application/wasm", OrionSiteServer.contentType("m.wasm"))
    }

    @Test fun aFolderMentionedInAReplyBecomesAnOpenSiteCard() {
        val text = "Files delivered to `/sdcard/Download/Orion/car-site/`:\n• index.html — the page"
        val cards = OrionArtifactCards.extract(text) { it == "/sdcard/Download/Orion/car-site" }
        val site = cards.single { it.kind == OrionArtifactCards.Kind.SITE }
        assertEquals("/sdcard/Download/Orion/car-site", site.target)
        assertTrue(OrionArtifactCards.extract(text) { false }.none { it.kind == OrionArtifactCards.Kind.SITE })
    }
}
