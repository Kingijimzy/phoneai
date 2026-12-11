package com.phoneai.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeSpaceProjectsTest {
    @Test fun newestProjectFirstAndDotFoldersSkipped() {
        val root = java.nio.file.Files.createTempDirectory("ws").toFile()
        val old = File(root, "old").apply { mkdirs(); setLastModified(1_000L) }
        val fresh = File(root, "fresh").apply { mkdirs(); setLastModified(System.currentTimeMillis()) }
        File(root, ".venv").mkdirs()
        val list = CodeSpaceModel.recentProjects(root)
        assertEquals(listOf("fresh", "old"), list.map { it.name })
        assertTrue(list[0].active)
        assertTrue(!list[1].active)
    }

    @Test fun runCommandPicksRunnerByExtension() {
        assertEquals("cd '/workspace/app' && python3 '/workspace/app/main.py'", CodeSpaceModel.runCommand(File("main.py"), "/workspace/app/main.py"))
        assertNull(CodeSpaceModel.runCommand(File("notes.md"), "/workspace/notes.md"))
    }

    @Test fun previewPicksHtmlFileOrFolderIndex() {
        val root = java.nio.file.Files.createTempDirectory("ws").toFile()
        val site = File(root, "site").apply { mkdirs() }
        File(site, "index.html").writeText("<p>hi</p>")
        assertEquals("index.html", CodeSpaceModel.previewPage(site)?.name)
        assertEquals("index.html", CodeSpaceModel.previewPage(File(site, "index.html"))?.name)
        assertNull(CodeSpaceModel.previewPage(root))
        assertNull(CodeSpaceModel.previewPage(null))
    }
}
