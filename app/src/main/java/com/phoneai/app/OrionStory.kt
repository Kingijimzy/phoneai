package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One short line per day, written by him and read back later, so he does not restart each morning. Last 30 days. */
internal object OrionStory {
    private const val FILE = "orion_story.json"
    private val lock = Any()
    private fun file(c: Context) = File(c.filesDir, FILE)

    private fun read(c: Context): List<Triple<Long, String, String>> = runCatching {
        val a = JSONArray(file(c).takeIf { it.exists() }?.readText() ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Triple(it.optLong("at"), it.optString("day"), it.optString("line")) }
    }.getOrDefault(emptyList())

    /** Newest last: (time, "day: line"). */
    fun recent(c: Context, n: Int): List<Pair<Long, String>> = synchronized(lock) { read(c).takeLast(n).map { it.first to (it.second + ": " + it.third) } }

    /** Writes or replaces today's line. */
    fun write(c: Context, line: String, now: Long = System.currentTimeMillis()): String {
        val clean = line.trim().replace("\n", " ").take(280)
        if (clean.isBlank()) return "empty line"
        OrionBeliefs.refusal(clean)?.let { return "not stored: $it" }
        val day = java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(now))
        synchronized(lock) {
            val kept = read(c).filter { it.second != day }.takeLast(29) + Triple(now, day, clean)
            file(c).writeText(JSONArray(kept.map { JSONObject().put("at", it.first).put("day", it.second).put("line", it.third) }).toString())
        }
        return "story line saved for $day"
    }

    fun promptBlock(c: Context): String = recent(c, 3).takeIf { it.isNotEmpty() }
        ?.joinToString(" / ") { it.second }?.let { "MY STORY LATELY (my own daily lines; continue the thread, do not restart): $it" }.orEmpty()
}
