package com.phoneai.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Orion's own record of what it did.
 *
 * The worldview store holds facts about the world; memory holds facts about Kingi; this holds
 * Orion's own recent history — the goal of a session, what actually happened, the lesson, and the
 * intention it carries into the next one. The runtime writes it after a verified outcome, never
 * from a model's claim, so it is evidence rather than a story Orion tells about itself.
 *
 * Append-only, bounded, and app-private. No arguments, screen text or credentials are stored.
 */
internal object OrionJournal {
    private const val FILE = "orion_journal.json"
    private const val MAX_ENTRIES = 60
    private const val MAX_FIELD = 600
    private val lock = Any()

    data class Entry(
        val at: Long,
        val goal: String,
        val outcome: String,
        val lesson: String,
        val intention: String,
        val verified: Boolean
    )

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

    fun append(
        c: Context,
        goal: String,
        outcome: String,
        lesson: String = "",
        intention: String = "",
        verified: Boolean = false
    ) {
        val safeGoal = goal.trim().take(MAX_FIELD)
        val safeOutcome = outcome.trim().take(MAX_FIELD)
        if (safeGoal.isBlank() && safeOutcome.isBlank()) return
        synchronized(lock) {
            val previous = read(c)
            val next = JSONArray()
            next.put(
                JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("goal", safeGoal)
                    .put("outcome", safeOutcome)
                    .put("lesson", lesson.trim().take(MAX_FIELD))
                    .put("intention", intention.trim().take(MAX_FIELD))
                    .put("verified", verified)
            )
            for (index in 0 until minOf(previous.length(), MAX_ENTRIES - 1)) {
                next.put(previous.getJSONObject(index))
            }
            write(c, next)
        }
    }

    fun recent(c: Context, limit: Int = 8): List<Entry> {
        val array = read(c)
        val out = mutableListOf<Entry>()
        for (index in 0 until minOf(array.length(), limit.coerceIn(1, MAX_ENTRIES))) {
            val item = runCatching { array.getJSONObject(index) }.getOrNull() ?: continue
            out.add(
                Entry(
                    item.optLong("at"),
                    item.optString("goal"),
                    item.optString("outcome"),
                    item.optString("lesson"),
                    item.optString("intention"),
                    item.optBoolean("verified")
                )
            )
        }
        return out
    }

    /** The most recent intention that was not confirmed complete, as plain text. */
    fun openIntention(c: Context): String =
        recent(c, 12).firstOrNull { it.intention.isNotBlank() && !it.verified }?.intention.orEmpty()

    fun promptBlock(c: Context, limit: Int = 5): String {
        val entries = recent(c, limit)
        if (entries.isEmpty()) return ""
        val format = SimpleDateFormat("dd MMM", Locale.US)
        return buildString {
            appendLine("MY OWN RECENT HISTORY (my journal, most recent first — this is what I actually did, not a guess):")
            entries.forEach { entry ->
                val day = format.format(Date(entry.at))
                val outcome = if (entry.outcome.isBlank()) "no recorded outcome" else entry.outcome
                append("- ").append(day).append(": ").append(entry.goal.take(120)).append(" → ").append(outcome.take(160))
                if (entry.lesson.isNotBlank()) append(" [lesson: ").append(entry.lesson.take(120)).append(']')
                appendLine()
            }
            append("When Kingi asks how you have been, what you learned, or what you were working on, answer from this list — and say when it is empty.")
        }
    }
}