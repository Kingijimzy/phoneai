package com.phoneai.app

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Checkpoints for long builds. Orion saves what is done, what is next, where the files live (phone paths, VPS folders,
 * commands) under a name; after a restart or in a new chat the open checkpoints are shown to him, so a Zelda-sized build
 * resumes where it stopped instead of starting over. Plain files in the app's private folder; nothing leaves the phone.
 */
internal object OrionBuildState {
    private const val MAX_TEXT = 12_000
    private const val MAX_FILES = 40

    private fun dir(c: Context) = File(c.filesDir, "build_state").apply { mkdirs() }
    internal fun safe(name: String): String = name.trim().lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').take(48)
    private fun file(c: Context, name: String) = File(dir(c), safe(name) + ".json")

    fun run(c: Context, a: JSONObject): String {
        val name = safe(a.optString("name"))
        return when (a.optString("action", "list").lowercase()) {
            "save" -> {
                if (name.isEmpty()) return "error: name is required"
                val text = a.optString("text").take(MAX_TEXT)
                if (text.isBlank()) return "error: text is required (done, next step, paths, commands)"
                if (!file(c, name).exists() && (dir(c).listFiles()?.size ?: 0) >= MAX_FILES) return "error: $MAX_FILES checkpoints already; clear one first"
                file(c, name).writeText(JSONObject().put("name", name).put("text", text).put("at", System.currentTimeMillis()).toString())
                "saved checkpoint '$name' (${text.length} chars)"
            }
            "load" -> {
                val f = file(c, name)
                if (name.isEmpty() || !f.exists()) "error: no checkpoint named '$name'" else JSONObject(f.readText()).optString("text")
            }
            "clear" -> if (name.isNotEmpty() && file(c, name).delete()) "cleared '$name'" else "error: no checkpoint named '$name'"
            "list" -> all(c).joinToString("\n") { "${it.first}: ${it.second.lineSequence().firstOrNull().orEmpty().take(120)}" }.ifBlank { "(no checkpoints)" }
            else -> "error: action must be save, load, list or clear"
        }
    }

    private fun all(c: Context): List<Pair<String, String>> =
        (dir(c).listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }.mapNotNull {
            runCatching { JSONObject(it.readText()).let { j -> j.optString("name") to j.optString("text") } }.getOrNull()
        }

    /** Shown to Orion at the start of a run: the most recent open checkpoints, first lines only. Empty when none. */
    fun block(c: Context): String {
        val items = all(c).take(4)
        if (items.isEmpty()) return ""
        return "OPEN BUILD CHECKPOINTS (resume these if the request continues one; build_state load <name> for the rest; build_state clear when finished):\n" +
            items.joinToString("\n") { "- ${it.first}: ${it.second.take(240).replace('\n', ' ')}" } + "\n"
    }
}
