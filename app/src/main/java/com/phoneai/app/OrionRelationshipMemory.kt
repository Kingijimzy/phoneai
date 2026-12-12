package com.phoneai.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What Orion knows about the working relationship, not just the facts.
 *
 * Memory already holds durable facts ("home city", "job"). This holds the things that make the
 * relationship continuous: the projects that keep coming back, the people who matter to them, the
 * standards Kingi keeps applying, and the commitments Orion made. Relevance is lexical and bounded;
 * nothing sensitive is stored, and an explicit correction from Kingi overwrites the note.
 */
internal object OrionRelationshipMemory {
    private const val FILE = "orion_relationship.json"
    private const val MAX_NOTES = 200
    private val lock = Any()

    data class Note(val kind: String, val subject: String, val detail: String, val at: Long)

    private fun file(c: Context) = File(c.filesDir, FILE)

    private fun read(c: Context): JSONArray = runCatching {
        JSONArray(AtomicFile(file(c)).openRead().bufferedReader().use { it.readText() })
    }.getOrDefault(JSONArray())

    private fun write(c: Context, array: JSONArray) {
        runCatching {
            val atomic = AtomicFile(file(c))
            val out = atomic.startWrite()
            try {
                out.write(array.toString().toByteArray())
                atomic.finishWrite(out)
            } catch (failure: Exception) {
                atomic.failWrite(out)
                throw failure
            }
        }
    }

    fun note(c: Context, kind: String, subject: String, detail: String) {
        val k = kind.trim().lowercase().take(24)
        val s = subject.trim().take(80)
        val d = detail.trim().take(300)
        if (s.isBlank() || d.isBlank()) return
        synchronized(lock) {
            val previous = read(c)
            val kept = JSONArray()
            for (index in 0 until previous.length()) {
                val item = runCatching { previous.getJSONObject(index) }.getOrNull() ?: continue
                // A newer note about the same kind and subject replaces the old one.
                if (item.optString("kind") == k && item.optString("subject").equals(s, ignoreCase = true)) continue
                kept.put(item)
            }
            kept.put(
                JSONObject()
                    .put("kind", k)
                    .put("subject", s)
                    .put("detail", d)
                    .put("at", System.currentTimeMillis())
            )
            if (kept.length() > MAX_NOTES) {
                val trimmed = JSONArray()
                for (index in kept.length() - MAX_NOTES until kept.length()) trimmed.put(kept.getJSONObject(index))
                write(c, trimmed)
            } else {
                write(c, kept)
            }
        }
    }

    fun all(c: Context): List<Note> {
        val array = read(c)
        val out = mutableListOf<Note>()
        for (index in 0 until array.length()) {
            val item = runCatching { array.getJSONObject(index) }.getOrNull() ?: continue
            out.add(Note(item.optString("kind"), item.optString("subject"), item.optString("detail"), item.optLong("at")))
        }
        return out
    }

    /** Top notes by token overlap with the request; falls back to the most recent. */
    fun relevant(c: Context, query: String, limit: Int = 4): List<Note> {
        val notes = all(c)
        if (notes.isEmpty()) return emptyList()
        val tokens = Regex("[a-zA-Z0-9]{3,}").findAll(query.lowercase()).map { it.value }.toSet()
        if (tokens.isEmpty()) return notes.sortedByDescending { it.at }.take(limit)
        return notes
            .map { note -> note to tokens.count { token -> (note.subject + " " + note.detail).lowercase().contains(token) } }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Note, Int>> { it.second }.thenByDescending { it.first.at })
            .take(limit)
            .map { it.first }
    }

    fun promptBlock(c: Context, query: String, limit: Int = 4): String {
        val notes = relevant(c, query, limit)
        if (notes.isEmpty()) return ""
        return buildString {
            appendLine("WHAT I KNOW ABOUT US (relationship notes, not world facts — use only where it fits):")
            notes.forEach { note -> appendLine("- ${note.kind}: ${note.subject} — ${note.detail.take(160)}") }
            append("Correct any of these the moment Kingi says they are wrong.")
        }
    }
}