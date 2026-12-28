package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What Orion did on his own, kept on the phone so Kingi can see it any time. The live thought stream only exists
 * while a chat run is busy, so everything Orion did between conversations (spoke first, kept a memory, learned a
 * skill, corrected himself, checked in) used to leave no trace. Entries here come from real events, never filler.
 */
internal object OrionOwnLog {
    private const val PREFS = "orion_own_log"
    private const val KEY = "entries"
    const val MAX = 80
    private val quiet = setOf("using", "checking")
    @Volatile private var app: Context? = null

    /** Called once any part of the app has a context, so a decision made deep in the code can still be recorded. */
    fun attach(c: Context) { app = c.applicationContext }

    data class Entry(val at: Long, val kind: String, val text: String)

    /** Pure: drops quiet kinds, blank text and repeats of the previous line, and keeps the newest [MAX]. */
    fun appended(old: List<Entry>, add: Entry): List<Entry> {
        if (add.kind in quiet || add.text.isBlank()) return old
        val last = old.lastOrNull()
        if (last != null && last.kind == add.kind && last.text == add.text) return old
        return (old + add).takeLast(MAX)
    }

    /** Pure: "12:41 · learned a skill — ..." with a day word when it was not today. */
    fun describe(e: Entry, now: Long, zoneOffsetMs: Long): String {
        fun day(t: Long) = (t + zoneOffsetMs) / 86_400_000L
        val minutes = (((e.at + zoneOffsetMs) % 86_400_000L) / 60_000L).toInt()
        val clock = "%02d:%02d".format(minutes / 60, minutes % 60)
        val when_ = when (day(now) - day(e.at)) { 0L -> clock; 1L -> "yesterday $clock"; else -> "${day(now) - day(e.at)}d ago" }
        return "$when_ · ${e.kind} — ${e.text}"
    }

    @Synchronized fun record(c: Context, kind: String, text: String, now: Long = System.currentTimeMillis()) {
        val p = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = appended(load(p.getString(KEY, "[]").orEmpty()), Entry(now, kind.trim().lowercase().take(30), text.replace(Regex("\\s+"), " ").trim().take(160)))
        p.edit().putString(KEY, JSONArray().also { a -> next.forEach { a.put(JSONObject().put("t", it.at).put("k", it.kind).put("x", it.text)) } }.toString()).apply()
    }

    /** For callers with no context at hand (the decision stream). */
    fun recordAttached(kind: String, text: String) { app?.let { runCatching { record(it, kind, text) } } }

    private fun load(raw: String): List<Entry> = runCatching {
        val a = JSONArray(raw)
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Entry(it.optLong("t"), it.optString("k"), it.optString("x")) } }
    }.getOrDefault(emptyList())

    /** Newest first. */
    fun recent(c: Context, n: Int = 12, now: Long = System.currentTimeMillis()): List<String> {
        val off = java.util.TimeZone.getDefault().getOffset(now).toLong()
        val raw = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty()
        return load(raw).takeLast(n).reversed().map { describe(it, now, off) }
    }

    /** One "checked in" line at most every three hours: what the heartbeat actually looked at. */
    fun heartbeat(c: Context, detail: String, now: Long = System.currentTimeMillis()) {
        val p = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (now - p.getLong("last_heartbeat", 0L) < 3 * 3_600_000L) return
        p.edit().putLong("last_heartbeat", now).apply()
        record(c, "checked in", detail, now)
    }
}
