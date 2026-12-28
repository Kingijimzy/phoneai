package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the Soul Watcher knows and remembers: its findings, what it handed to its worker, what the worker reported, and notes either brain leaves it.
 * Bounded, app-private, no secrets. It joins the shared recall index, so chat Orion's memory search finds it too: two brains, one body, one memory.
 */
internal object OrionWatcherMemory {
    data class Note(val at: Long, val kind: String, val text: String)

    private const val FILE = "orion_watcher_notes.json"
    private const val MAX = 80
    private val lock = Any()

    private fun file(c: Context) = File(c.filesDir, FILE)

    fun all(c: Context): List<Note> = synchronized(lock) {
        runCatching {
            val a = JSONArray(file(c).takeIf { it.exists() }?.readText() ?: "[]")
            (0 until a.length()).map { val o = a.getJSONObject(it); Note(o.optLong("at"), o.optString("kind"), o.optString("text")) }
        }.getOrDefault(emptyList())
    }

    fun add(c: Context, kind: String, text: String, now: Long = System.currentTimeMillis()): String {
        OrionBeliefs.refusal(text)?.let { return "not stored: $it" }
        val t = text.trim().take(500)
        synchronized(lock) {
            val keep = (all(c) + Note(now, kind.trim().lowercase().take(20).ifBlank { "note" }, t)).takeLast(MAX)
            runCatching { file(c).writeText(JSONArray(keep.map { JSONObject().put("at", it.at).put("kind", it.kind).put("text", it.text) }).toString()) }
        }
        return "watcher noted: ${t.take(80)}"
    }

    /** Pure: notes that share the most words with the question, newest first on ties. */
    fun rank(notes: List<Note>, query: String, limit: Int = 5): List<Note> {
        val q = OrionMemoryIndex.tokens(query)
        if (q.isEmpty()) return notes.takeLast(limit).reversed()
        return notes.map { it to q.intersect(OrionMemoryIndex.tokens(it.kind + " " + it.text)).size }
            .filter { it.second > 0 }.sortedWith(compareByDescending<Pair<Note, Int>> { it.second }.thenByDescending { it.first.at })
            .take(limit).map { it.first }
    }

    /** Chat Orion asks the watcher: what it remembers about this, plus what it sees waiting right now. */
    fun answer(c: Context, question: String): String {
        val known = rank(all(c), question).joinToString("\n") { "- [" + it.kind + "] " + it.text }.ifBlank { "nothing in my own notes on that yet" }
        val waiting = OrionSecondBrain.listing(c)
        return "WATCHER: what I remember:\n$known\nWhat I see waiting now:\n$waiting"
    }
}
