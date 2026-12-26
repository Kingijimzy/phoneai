package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Which route works for which place, learned from what actually happened. A route is a tool plus the target it reaches (a host, the VPS,
 * GitHub). A failure is written down with its reason, a success is written down with the command, and the next call is checked before it
 * runs: if this route failed and another is known to work for the same target, he is pointed at the one that works instead of trying the
 * wrong one first. The same command is never fired twice in a row after it failed. A refusal is soft: asking again goes through.
 */
internal object OrionTargetRoutes {
    private const val PREFS = "orion_routes"
    private const val TTL_MS = 3L * 24 * 3_600_000L
    private val CMD_KEYS = listOf("command", "cmd", "code", "script", "text", "query", "url")
    private val URL = Regex("""https?://([A-Za-z0-9.\-]+)""")
    private val HOST_CMD = Regex("""\b(?:ssh|scp|rsync|sftp)\s+(?:-[piloFJPcDLRWbeEImOSw]\s+\S+\s+|-\S+\s+)*(?:\S+@)?([A-Za-z0-9.\-]+)""")
    private val ERR_LINE = Regex("""(?i)(error|denied|not found|refused|no such|cannot|can't|failed|invalid|blocked|unauthori[sz]ed|forbidden|404|403|401)""")

    fun commandOf(args: JSONObject): String = CMD_KEYS.firstNotNullOfOrNull { k -> args.optString(k).takeIf { it.isNotBlank() } } ?: args.toString().take(200)

    fun targetOf(cmd: String): String? {
        val c = cmd.lowercase()
        if ("vps.sh" in c || Regex("""\bvps\b""").containsMatchIn(c)) return "vps"
        URL.find(cmd)?.groupValues?.get(1)?.lowercase()?.let { return it }
        return HOST_CMD.find(cmd)?.groupValues?.get(1)?.lowercase()
    }

    fun familyOf(tool: String, cmd: String): String {
        val target = targetOf(cmd)
        val lead = cmd.trim().split(Regex("\\s+")).take(2).joinToString(" ").lowercase().take(40)
        return tool + ":" + (target ?: lead)
    }

    fun errorOf(result: String): String = result.lineSequence().firstOrNull { ERR_LINE.containsMatchIn(it) }?.trim()?.take(120) ?: result.trim().take(120)

    class Book(val json: JSONObject = JSONObject()) {
        private fun f() = json.optJSONObject("f") ?: JSONObject().also { json.put("f", it) }
        private fun g() = json.optJSONObject("g") ?: JSONObject().also { json.put("g", it) }

        fun failure(family: String, error: String, now: Long) {
            val prev = f().optJSONObject(family)
            f().put(family, JSONObject().put("n", (prev?.optInt("n") ?: 0) + 1).put("e", error).put("t", now))
        }

        fun success(family: String, target: String?, example: String, now: Long) {
            f().remove(family)
            if (target != null) g().put(target, JSONObject().put("fam", family).put("ex", example.take(160)).put("t", now))
        }

        fun failedBefore(family: String, now: Long): JSONObject? = f().optJSONObject(family)?.takeIf { now - it.optLong("t") < TTL_MS }
        fun goodFor(target: String?, now: Long): JSONObject? = target?.let { g().optJSONObject(it) }?.takeIf { now - it.optLong("t") < TTL_MS }

        fun goodList(now: Long): List<Pair<String, JSONObject>> = g().keys().asSequence().mapNotNull { k -> g().optJSONObject(k)?.takeIf { now - it.optLong("t") < TTL_MS }?.let { k to it } }.sortedByDescending { it.second.optLong("t") }.toList()
        fun failList(now: Long): List<Pair<String, JSONObject>> = f().keys().asSequence().mapNotNull { k -> f().optJSONObject(k)?.takeIf { now - it.optLong("t") < TTL_MS }?.let { k to it } }.sortedByDescending { it.second.optLong("t") }.toList()
    }

    private var lastFailedKey = ""
    private var actionsSince = 0
    private var lastBlockedKey = ""

    internal fun resetForTest() { lastFailedKey = ""; actionsSince = 0; lastBlockedKey = "" }

    /** Pure decision: null lets the call through. */
    fun decide(book: Book, tool: String, cmd: String, now: Long): String? {
        val key = tool + "|" + cmd.trim()
        val family = familyOf(tool, cmd)
        if (key == lastBlockedKey) { lastBlockedKey = ""; return null } // asked again on purpose: it goes through once
        if (key == lastFailedKey && actionsSince == 0) {
            lastBlockedKey = key
            return "ROUTE MEMORY: this exact command just failed (${book.failedBefore(family, now)?.optString("e").orEmpty()}). Change something first (the route, the input or the tool), then run it."
        }
        val bad = book.failedBefore(family, now) ?: return null
        val good = book.goodFor(targetOf(cmd), now) ?: return null
        if (good.optString("fam") == family) return null
        lastBlockedKey = key
        return "ROUTE MEMORY: $family failed before (${bad.optString("e")}). For this target the route that worked was ${good.optString("fam")}: ${good.optString("ex")}. Use that one; if it fails too, run this again and it will go through."
    }

    fun observe(book: Book, tool: String, cmd: String, result: String, failed: Boolean, now: Long) {
        val family = familyOf(tool, cmd)
        if (failed) { book.failure(family, errorOf(result), now); lastFailedKey = tool + "|" + cmd.trim(); actionsSince = 0 }
        else { book.success(family, targetOf(cmd), cmd, now); actionsSince++ }
    }

    fun noteOther() { actionsSince++ }

    fun block(book: Book, request: String, now: Long): String {
        val words = request.lowercase().split(Regex("[^a-z0-9.]+")).filter { it.length > 2 }.toSet()
        val good = book.goodList(now).sortedByDescending { (k, _) -> if (words.any { it in k || k in it }) 1 else 0 }.take(4)
        val bad = book.failList(now).take(3)
        if (good.isEmpty() && bad.isEmpty()) return ""
        return buildString {
            if (good.isNotEmpty()) append("ROUTES THAT WORKED (start with these): " + good.joinToString(" | ") { (k, v) -> "$k via ${v.optString("fam").substringBefore(':')}: ${v.optString("ex")}" } + ". ")
            if (bad.isNotEmpty()) append("ROUTES THAT FAILED (do not start with these): " + bad.joinToString(" | ") { (k, v) -> "$k (${v.optString("e")})" } + ".")
        }.trim()
    }

    // ---- device ----
    private fun load(c: Context) = Book(runCatching { JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("book", "{}")!!) }.getOrDefault(JSONObject()))
    private fun save(c: Context, b: Book) { runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("book", b.json.toString()).apply() } }

    fun check(c: Context, tool: String, args: JSONObject, now: Long = System.currentTimeMillis()): String? =
        decide(load(c), tool, commandOf(args), now)

    fun record(c: Context, tool: String, args: JSONObject, result: String, failed: Boolean, now: Long = System.currentTimeMillis()) {
        if (result.startsWith("ROUTE MEMORY") || result.startsWith("BLOCKED BY STATE") || result.startsWith("PAUSED BY STATE")) return
        val b = load(c); observe(b, tool, commandOf(args), result, failed, now); save(c, b)
    }

    fun promptBlock(c: Context, request: String, now: Long = System.currentTimeMillis()): String = block(load(c), request, now)
}
