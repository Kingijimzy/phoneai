package com.phoneai.app

import java.io.File

/** Finds what Orion has made and kept on disk: pictures, projects and documents. Pure file work, no Android needed. */
internal object OrionLibraryScan {
    data class Item(val file: File, val name: String, val bytes: Long, val modified: Long)
    data class Project(val dir: File, val files: Int, val bytes: Long, val modified: Long)

    private val pictureExt = setOf("png", "jpg", "jpeg", "webp", "gif")
    private val documentExt = setOf("html", "htm", "md", "pdf", "docx", "xlsx", "pptx", "txt", "csv", "json")
    /** Folders that are machinery, not things Orion made for Kingi. */
    private val skip = setOf("skills", "node_modules", ".git", "__pycache__", ".cache", "venv", ".venv")

    private fun walk(root: File, depth: Int, visit: (File) -> Unit) {
        if (depth < 0 || !root.isDirectory) return
        for (f in root.listFiles().orEmpty()) {
            if (f.name.startsWith(".") || f.name in skip) continue
            if (f.isDirectory) walk(f, depth - 1, visit) else visit(f)
        }
    }

    private fun items(roots: List<File>, ext: Set<String>, limit: Int): List<Item> {
        val out = ArrayList<Item>()
        roots.forEach { r -> walk(r, 5) { f -> if (f.extension.lowercase() in ext) out += Item(f, f.name, f.length(), f.lastModified()) } }
        return out.sortedByDescending { it.modified }.distinctBy { it.file.absolutePath }.take(limit)
    }

    fun pictures(roots: List<File>, limit: Int = 60): List<Item> = items(roots, pictureExt, limit)
    fun documents(roots: List<File>, limit: Int = 40): List<Item> = items(roots, documentExt, limit)

    /** Each top-level folder of the workspace is a project. */
    fun projects(workspace: File): List<Project> =
        workspace.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") && it.name !in skip }.map { dir ->
            var n = 0; var bytes = 0L; var newest = dir.lastModified()
            walk(dir, 6) { f -> n++; bytes += f.length(); if (f.lastModified() > newest) newest = f.lastModified() }
            Project(dir, n, bytes, newest)
        }.sortedByDescending { it.modified }
}
