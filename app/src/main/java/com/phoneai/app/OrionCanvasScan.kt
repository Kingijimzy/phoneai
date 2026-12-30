package com.phoneai.app

import java.io.File

/** The pages Orion has designed: newest first, skipping dependency folders and hidden ones. */
internal object OrionCanvasScan {
    private val SKIP = setOf("node_modules", "build", "dist-info", "site-packages", "vendor")

    fun designs(root: File, limit: Int = 24): List<File> =
        root.walkTopDown().maxDepth(5)
            .onEnter { it == root || (!it.name.startsWith(".") && it.name !in SKIP) }
            .filter { it.isFile && (it.name.endsWith(".html", true) || it.name.endsWith(".htm", true)) }
            .take(400).toList()
            .sortedByDescending { it.lastModified() }
            .take(limit)

    fun label(file: File): String {
        val name = file.name.substringBeforeLast('.')
        val folder = file.parentFile?.name.orEmpty()
        return if (name.equals("index", true)) folder else "$folder / $name"
    }
}
