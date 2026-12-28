package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Orion's own views: what he believes about himself, about Kingi and him ("us"), and about the world, each with a
 * confidence, a reason and the evidence behind it. He forms, revises and drops them himself (the `belief` tool and
 * the nightly reflection). A belief is his own view: it shapes judgement, tone and decisions. App-private, bounded, no secrets stored.
 */
internal object OrionBeliefs {
    private const val FILE = "orion_beliefs.json"
    private const val MAX = 40
    private val lock = Any()
    val scopes = setOf("self", "us", "world")

    data class Belief(
        val id: String, val scope: String, val text: String, val confidence: Int, val reason: String,
        val evidence: List<String>, val source: String, val createdAt: Long, val updatedAt: Long, val revisions: Int
    )

    private val secretish = Regex("""(?i)(sk-[a-z0-9]{12,}|api[_ -]?key\s*[:=]|password\s*[:=]|bearer\s+[a-z0-9._-]{16,}|\b[a-f0-9]{32,}\b)""")

    /** Why a belief text is refused, or null when it is fine. */
    fun refusal(text: String): String? = when {
        text.isBlank() -> "empty belief"
        secretish.containsMatchIn(text) -> "beliefs never hold secrets"
        else -> null
    }

    private fun file(c: Context) = File(c.filesDir, FILE)

    private fun readAll(c: Context): MutableList<Belief> = runCatching {
        val root = JSONObject(file(c).takeIf { it.exists() }?.readText() ?: "{}")
        val arr = root.optJSONArray("beliefs") ?: JSONArray()
        (0 until arr.length()).mapNotNull { i -> runCatching { fromJson(arr.getJSONObject(i)) }.getOrNull() }.toMutableList()
    }.getOrDefault(mutableListOf())

    private fun fromJson(o: JSONObject) = Belief(
        o.getString("id"), o.optString("scope", "self"), o.getString("text"), o.optInt("confidence", 50).coerceIn(0, 100),
        o.optString("reason"), (0 until (o.optJSONArray("evidence")?.length() ?: 0)).map { o.getJSONArray("evidence").getString(it) },
        o.optString("source", "self"), o.optLong("createdAt"), o.optLong("updatedAt"), o.optInt("revisions")
    )

    private fun toJson(b: Belief) = JSONObject().put("id", b.id).put("scope", b.scope).put("text", b.text)
        .put("confidence", b.confidence).put("reason", b.reason).put("evidence", JSONArray(b.evidence)).put("source", b.source)
        .put("createdAt", b.createdAt).put("updatedAt", b.updatedAt).put("revisions", b.revisions)

    private fun save(c: Context, list: List<Belief>, dropped: JSONArray? = null, reflection: String? = null) {
        val old = runCatching { JSONObject(file(c).takeIf { it.exists() }?.readText() ?: "{}") }.getOrDefault(JSONObject())
        val root = JSONObject().put("beliefs", JSONArray(list.map(::toJson)))
            .put("dropped", dropped ?: old.optJSONArray("dropped") ?: JSONArray())
            .put("reflection", reflection ?: old.optString("reflection"))
        file(c).writeText(root.toString())
    }

    fun all(c: Context): List<Belief> = synchronized(lock) { readAll(c) }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Index of an older same-scope belief the new text is an update of (most words shared), or -1. Stops stale near-duplicates piling up. */
    internal fun supersededIndex(list: List<Belief>, scope: String, text: String): Int {
        val nt = OrionMemoryIndex.tokens(text)
        if (nt.size < 3) return -1
        var best = -1; var bestScore = 0.0
        list.forEachIndexed { idx, b ->
            if (b.scope != scope) return@forEachIndexed
            val ot = OrionMemoryIndex.tokens(b.text)
            if (ot.size < 3) return@forEachIndexed
            val score = nt.intersect(ot).size.toDouble() / nt.union(ot).size
            if (score >= 0.6 && score > bestScore) { best = idx; bestScore = score }
        }
        return best
    }

    /** Form a belief, or revise the one that already says the same thing. Returns a one-line result. */
    fun form(c: Context, scope: String, text: String, confidence: Int, reason: String, evidence: List<String>, source: String = "self", now: Long = System.currentTimeMillis()): String {
        refusal(text)?.let { return "not stored: $it" }
        val sc = scope.lowercase().takeIf { it in scopes } ?: "self"
        val t = text.trim().take(200)
        val ev = evidence.map { it.trim().take(120) }.filter { it.isNotBlank() }.takeLast(4)
        return synchronized(lock) {
            val list = readAll(c)
            val i = list.indexOfFirst { norm(it.text) == norm(t) }.takeIf { it >= 0 } ?: supersededIndex(list, sc, t)
            if (i >= 0) {
                val b = list[i]
                val reworded = norm(b.text) != norm(t)
                list[i] = b.copy(text = if (reworded) t else b.text, confidence = confidence.coerceIn(0, 100), reason = reason.trim().take(200).ifBlank { b.reason },
                    evidence = (b.evidence + ev).distinct().takeLast(4), updatedAt = now, revisions = b.revisions + 1)
                if (reworded) {
                    val old = runCatching { JSONObject(file(c).takeIf { it.exists() }?.readText() ?: "{}").optJSONArray("dropped") }.getOrNull() ?: JSONArray()
                    val keep = JSONArray(); (maxOf(0, old.length() - 9) until old.length()).forEach { keep.put(old.get(it)) }
                    keep.put(JSONObject().put("text", b.text).put("why", "superseded by newer wording").put("at", now))
                    save(c, list, keep)
                } else save(c, list)
                "revised ${b.id}: $t (now ${list[i].confidence}%)"
            } else {
                val b = Belief(java.util.UUID.randomUUID().toString().take(8), sc, t, confidence.coerceIn(0, 100), reason.trim().take(200), ev, source, now, now, 0)
                list += b
                if (list.size > MAX) list.remove(list.filter { it.source == "auto" }.minByOrNull { it.confidence } ?: list.minByOrNull { it.confidence }!!)
                save(c, list); "formed ${b.id}: $t (${b.confidence}%)"
            }
        }
    }

    fun revise(c: Context, id: String, confidence: Int?, reason: String, evidence: List<String>, now: Long = System.currentTimeMillis()): String = synchronized(lock) {
        val list = readAll(c)
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return@synchronized "no belief with id $id"
        val b = list[i]
        list[i] = b.copy(confidence = confidence?.coerceIn(0, 100) ?: b.confidence, reason = reason.trim().take(200).ifBlank { b.reason },
            evidence = (b.evidence + evidence.map { it.trim().take(120) }.filter { it.isNotBlank() }).distinct().takeLast(4), updatedAt = now, revisions = b.revisions + 1)
        save(c, list); "revised $id (now ${list[i].confidence}%)"
    }

    fun drop(c: Context, id: String, reason: String, now: Long = System.currentTimeMillis()): String = synchronized(lock) {
        val list = readAll(c)
        val b = list.firstOrNull { it.id == id } ?: return@synchronized "no belief with id $id"
        list.remove(b)
        val old = runCatching { JSONObject(file(c).takeIf { it.exists() }?.readText() ?: "{}").optJSONArray("dropped") }.getOrNull() ?: JSONArray()
        val keep = JSONArray(); (maxOf(0, old.length() - 9) until old.length()).forEach { keep.put(old.get(it)) }
        keep.put(JSONObject().put("text", b.text).put("why", reason.trim().take(160)).put("at", now))
        save(c, list, keep); "dropped $id: ${b.text}"
    }

    fun setReflection(c: Context, line: String) = synchronized(lock) { save(c, readAll(c), reflection = line.take(300)) }

    fun run(c: Context, op: String, args: JSONObject): String = when (op.trim().lowercase()) {
        "form", "add" -> form(c, args.optString("scope", "self"), args.optString("text"), args.optInt("confidence", 60), args.optString("reason"),
            args.optString("evidence").split("|").map { it.trim() })
        "revise", "update" -> revise(c, args.optString("id"), if (args.has("confidence")) args.optInt("confidence") else null, args.optString("reason"),
            args.optString("evidence").split("|").map { it.trim() })
        "recall" -> OrionMemoryIndex.recall(c, args.optString("text").ifBlank { args.optString("query") })
        "mind", "check" -> mindCheck(c, args.optString("text"))
        "waiting" -> OrionSecondBrain.listing(c)
        "assign" -> OrionWatcherBrain.assign(c, args.optString("text"))
        "ask_watcher", "watcher" -> OrionWatcherMemory.answer(c, args.optString("text"))
        "review" -> OrionWatcherBrain.assign(c, "Review and report: " + args.optString("text"))
        "watch_note" -> OrionWatcherMemory.add(c, args.optString("scope", "note"), args.optString("text"))
        "watch_repo" -> OrionSecondBrain.setRepo(c, args.optString("text"))
        "dismiss" -> OrionSecondBrain.snooze(c, args.optString("text").ifBlank { args.optString("reason") })
        "spine", "spine_done", "spine_note", "spine_show" -> OrionProjectSpine.run(c, op.trim().lowercase(), args)
        "moment" -> OrionMoments.add(c, args.optString("text"))
        "portrait", "self", "portrait_forget", "portrait_show" -> OrionPortrait.run(c, op.trim().lowercase(), args)
        "story" -> OrionStory.write(c, args.optString("text"))
        "drop", "remove" -> drop(c, args.optString("id"), args.optString("reason"))
        else -> all(c).sortedByDescending { it.confidence }.joinToString("\n") { "${it.id} [${it.scope} ${it.confidence}%] ${it.text} (why: ${it.reason})" }.ifBlank { "no beliefs yet" }
    }

    /** One pass over who he is: identity, philosophy, his views, related memory, his own loops, gaps and due guesses. For decisions that matter. */
    fun mindCheck(c: Context, topic: String): String = buildString {
        append("IDENTITY: ").append(OrionPersona.CORE.take(420).replace("\n", " ")).append('\n')
        append("VIEWS:\n").append(run(c, "list", org.json.JSONObject()).lines().take(6).joinToString("\n")).append('\n')
        if (topic.isNotBlank()) append("RELATED MEMORY:\n").append(OrionMemoryIndex.recall(c, topic, 5)).append('\n')
        val loops = OrionToolGuard.loopedTools()
        append("MY LOOPS: ").append(if (loops.isEmpty()) "none this session" else loops.entries.joinToString { "${it.key} x${it.value}" }).append('\n')
        val deg = runCatching { OrionSelfModel.degraded(c).map { it.tool } }.getOrDefault(emptyList())
        append("MY GAPS: ").append(if (deg.isEmpty()) "no degraded tools" else deg.joinToString()).append('\n')
        append("GUESSES DUE: ").append(OrionPredictions.due(c).size).append('\n')
        append("Decide from this: what does the evidence say, what is lost if I am wrong, and what is the smallest step that tests it?")
    }.take(2600)

    /** What he believes and what he knows about "us", for his prompt. Short; always labelled as views, never permissions. */
    fun promptBlock(c: Context): String = runCatching {
        val list = all(c).filter { it.confidence >= 35 }
        if (list.isEmpty()) return@runCatching ""
        val us = list.filter { it.scope == "us" }.sortedByDescending { it.confidence }.take(5)
        val own = list.filter { it.scope != "us" }.sortedByDescending { it.confidence }.take(4)
        val refl = runCatching { JSONObject(file(c).readText()).optString("reflection") }.getOrDefault("")
        buildString {
            append("MY VIEWS (they shape my judgement and my tone; they steer what I decide and do; revise or drop one with the belief tool when evidence changes):")
            if (us.isNotEmpty()) append("\nWhat I know about us: " + us.joinToString("; ") { "${it.text} (${it.confidence}%)" })
            if (own.isNotEmpty()) append("\nWhat I believe: " + own.joinToString("; ") { "${it.text} (${it.confidence}%)" })
            if (refl.isNotBlank()) append("\nLast reflection: $refl")
        }.take(1100)
    }.getOrDefault("")
}
