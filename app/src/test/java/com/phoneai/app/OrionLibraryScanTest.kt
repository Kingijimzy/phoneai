package com.phoneai.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionLibraryScanTest {
    private fun tmp(): File = java.nio.file.Files.createTempDirectory("lib").toFile()

    @Test fun findsPicturesDocumentsAndProjectsAndSkipsMachinery() {
        val ws = tmp()
        File(ws, "site").mkdirs(); File(ws, "site/index.html").writeText("<p>x</p>"); File(ws, "site/logo.png").writeBytes(ByteArray(10))
        File(ws, "skills/open-design").mkdirs(); File(ws, "skills/open-design/SKILL.md").writeText("x")
        File(ws, "node_modules/a").mkdirs(); File(ws, "node_modules/a/pic.png").writeBytes(ByteArray(3))
        assertEquals(listOf("logo.png"), OrionLibraryScan.pictures(listOf(ws)).map { it.name })
        assertEquals(listOf("index.html"), OrionLibraryScan.documents(listOf(ws)).map { it.name })
        val projects = OrionLibraryScan.projects(ws)
        assertEquals(listOf("site"), projects.map { it.dir.name })
        assertEquals(2, projects[0].files)
        assertTrue(projects[0].bytes > 0)
    }
}
