package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Remembers where the things Orion built actually live. A real session: Orion built a site into
 * /sdcard/Download/Orion/car-site/, and when Kingi said "run it" there was nothing in context to say where that
 * was, so the direct route was lost and it went searching again. Every successful file write is folded into a
 * short "built" list that rides in the world state, so "run it / open it / change it" starts from the real path.
 */
internal object OrionWorkProducts {
    data class Item(val dir: String, val files: Int, val last: String, val tool: String, val at: Long)

    private const val PREFS = "orion_work_products"
    private const val MAX = 6
    private val writeTools = setOf("save_file", "dev_write", "workspace_write", "show_file", "project_create", "studio")

    internal fun pathOf(args: JSONObject): String {
        for (k in listOf("path", "filename", "file", "dir", "directory", "name")) {
            val v = args.optString(k).trim()
            if (v.isNotEmpty()) return v
        }
        return ""
    }

    /** Pure: fold one written path into the list. Files in the same folder group together; newest first. */
    internal fun fold(items: List<Item>, path: String, tool: String, now: Long, max: Int = MAX): List<Item> {
        if (path.isBlank()) return items
        val slash = path.lastIndexOf('/')
        val dir = if (slash > 0) path.substring(0, slash) else "(workspace)"
        val file = if (slash >= 0) path.substring(slash + 1) else path
        // A site is one project, not one folder per subfolder: css/ and js/ belong to the folder above them.
        fun under(child: String, parent: String) = child == parent || child.startsWith("$parent/")
        val related = items.filter { under(dir, it.dir) || under(it.dir, dir) }
        val root = (related.map { it.dir } + dir).minByOrNull { it.length } ?: dir
        val files = related.sumOf { it.files } + 1
        val merged = Item(root, files, file, tool, now)
        return (listOf(merged) + items.filter { it !in related }).take(max)
    }

    fun record(c: Context, tool: String, args: JSONObject, result: String) {
        if (tool !in writeTools || OrionReflexion.looksFailed(result)) return
        val path = pathOf(args)
        if (path.isBlank()) return
        val next = fold(load(c), path, tool, System.currentTimeMillis())
        save(c, next)
    }

    fun recent(c: Context): List<Item> = load(c)

    fun toJson(items: List<Item>): JSONArray = JSONArray().also { arr ->
        items.forEach { arr.put(JSONObject().put("dir", it.dir).put("files", it.files).put("last", it.last).put("tool", it.tool).put("at", it.at)) }
    }

    private fun load(c: Context): List<Item> = runCatching {
        val arr = JSONArray(c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("items", "[]"))
        (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Item(o.optString("dir"), o.optInt("files"), o.optString("last"), o.optString("tool"), o.optLong("at")) } }
    }.getOrDefault(emptyList())

    private fun save(c: Context, items: List<Item>) {
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("items", toJson(items).toString()).apply()
    }
}
