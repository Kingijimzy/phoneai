package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrionWorkProductsTest {
    @Test fun groupsFilesByFolderNewestFirst() {
        var l = emptyList<OrionWorkProducts.Item>()
        l = OrionWorkProducts.fold(l, "/sdcard/Download/Orion/car-site/index.html", "save_file", 1)
        l = OrionWorkProducts.fold(l, "/sdcard/other/a.txt", "dev_write", 2)
        l = OrionWorkProducts.fold(l, "/sdcard/Download/Orion/car-site/js/app.js", "save_file", 3)
        l = OrionWorkProducts.fold(l, "/sdcard/Download/Orion/car-site/css/style.css", "save_file", 4)
        assertEquals("/sdcard/Download/Orion/car-site", l[0].dir)
        assertEquals(2, l.size)
        assertEquals(3, l[0].files)
        assertEquals("/sdcard/other", l[1].dir)
    }

    @Test fun bareFilenameLandsInWorkspaceAndBlankIsIgnored() {
        val l = OrionWorkProducts.fold(emptyList(), "notes.md", "workspace_write", 1)
        assertEquals("(workspace)", l[0].dir)
        assertEquals("notes.md", l[0].last)
        assertEquals(l, OrionWorkProducts.fold(l, "  ", "save_file", 2))
    }

    @Test fun keepsOnlyTheMostRecentFolders() {
        var l = emptyList<OrionWorkProducts.Item>()
        for (i in 1..9) l = OrionWorkProducts.fold(l, "/p$i/f", "save_file", i.toLong())
        assertEquals(6, l.size)
        assertEquals("/p9", l[0].dir)
    }

    @Test fun pathComesFromTheFirstUsefulArgument() {
        assertEquals("/a/b.txt", OrionWorkProducts.pathOf(JSONObject("""{"content":"x","path":"/a/b.txt"}""")))
        assertEquals("", OrionWorkProducts.pathOf(JSONObject("""{"content":"x"}""")))
    }
}

class OrionSpeedSectionsTest {
    @Test fun onlySlowSectionsAreKeptAndWorstFirst() {
        OrionSpeedTrace.clearForTest()
        OrionSpeedTrace.noteSection("fast", 10)
        OrionSpeedTrace.noteSection("git", 900)
        OrionSpeedTrace.noteSection("memory", 300)
        OrionSpeedTrace.noteSection("git", 400)
        assertEquals(listOf("git" to 900L, "memory" to 300L), OrionSpeedTrace.slowestSections())
    }
}
