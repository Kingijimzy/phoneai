package com.phoneai.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OrionCanvasScanTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun newestPagesFirstWithoutDependencyFolders() {
        fun page(path: String, at: Long) = File(tmp.root, path).also { it.parentFile?.mkdirs(); it.writeText("<p>x</p>"); it.setLastModified(at) }
        page("designs/shop/index.html", 1_000_000L)
        page("designs/shop/cart.html", 2_000_000L)
        page("designs/node_modules/a.html", 3_000_000L)
        page("notes.md", 4_000_000L)
        val found = OrionCanvasScan.designs(tmp.root)
        assertEquals(listOf("shop / cart", "shop"), found.map { OrionCanvasScan.label(it) })
    }
}
