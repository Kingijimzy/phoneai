package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Orion's own beliefs: positions he holds, how sure he is of each, the reason behind it, and how the view changed.
 *
 * Separate from [OrionWorldview], which stores dated facts about the world. A belief is a stance Orion takes and
 * defends with reasons. It is revisable: every change keeps the old wording in history so he can see what moved him.
 * The owner can read, edit or drop any belief on the Mind page. A belief never grants permission or authority.
 */
internal object OrionBeliefs {
    data class Belief(
        val id: String,
        val text: String,
        val confidence: Int,
        val evidence: String,
        val source: String,
        val createdAt: Long,
        val updatedAt: Long,
        val history: List<String> = emptyList()
    )

    private const val PREFS = "orion_beliefs"
    private const val MAX = 24
    private const val MAX_HISTORY = 6
    private const val MAX_TEXT = 240
    private const val MAX_EVIDENCE = 240

    fun clampConfidence(v: Int): Int = v.coerceIn(1, 100)

    private fun clean(s: String, max: Int): String = s.trim().replace(Regex("\\s+"), " ").take(max)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(c: Context): List<Belief> = runCatching {
        val a = JSONArray(prefs(c).getString("beliefs", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val h = o.optJSONArray("h") ?: JSONArray()
            Belief(
                id = o.optString("id"),
                text = o.optString("t"),
                confidence = clampConfidence(o.optInt("c", 60)),
                evidence = o.optString("e"),
                source = o.optString("s"),
                createdAt = o.optLong("at"),
                updatedAt = o.optLong("up", o.optLong("at")),
                history = (0 until h.length()).map { h.optString(it) }
            )
        }
    }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }

    private fun save(c: Context, list: List<Belief>) {
        val a = JSONArray()
        list.sortedBy { it.updatedAt }.takeLast(MAX).forEach { b ->
            a.put(JSONObject().apply {
                put("id", b.id).put("t", b.text).put("c", b.confidence).put("e", b.evidence)
                put("s", b.source).put("at", b.createdAt).put("up", b.updatedAt)
                put("h", JSONArray(b.history.takeLast(MAX_HISTORY)))
            })
        }
        prefs(c).edit().putString("beliefs", a.toString()).apply()
    }

    private fun nextId(c: Context): String {
        val n = prefs(c).getInt("next", 1)
        prefs(c).edit().putInt("next", n + 1).apply()
        return "b$n"
    }

    fun clearAll(c: Context) = save(c, emptyList())

    private fun find(all: List<Belief>, key: String): Belief? {
        val k = key.trim()
        if (k.isBlank()) return null
        return all.firstOrNull { it.id.equals(k, true) }
            ?: all.firstOrNull { it.text.contains(k, true) }
            ?: all.firstOrNull { k.contains(it.text.take(40), true) }
    }

    /** Holds a new belief, or revises the matching one. Returns a plain status line. */
    fun hold(
        c: Context,
        text: String,
        confidence: Int = 70,
        evidence: String = "",
        source: String = "my own reasoning",
        now: Long = System.currentTimeMillis()
    ): String {
        val t = clean(text, MAX_TEXT)
        if (t.length < 8) return "error: belief is too short"
        val ev = clean(evidence, MAX_EVIDENCE)
        val s = clean(source, 80).ifBlank { "my own reasoning" }
        if (OrionActionLedger.looksSecret(t) || OrionActionLedger.looksSecret(ev) || OrionActionLedger.looksSecret(s)) {
            return "error: that looks like a secret; beliefs never hold secrets"
        }
        val all = list(c)
        val same = all.firstOrNull { it.text.take(40).equals(t.take(40), true) }
        if (same != null) return revise(c, same.id, t, confidence, ev, now)
        val b = Belief(nextId(c), t, clampConfidence(confidence), ev, s, now, now)
        save(c, all + b)
        showOnBody(t)
        return "ok: holding (confidence ${b.confidence}%): $t" + (if (ev.isNotBlank()) " — because $ev" else "")
    }

    /** Revises a belief by id, or by a phrase in its wording. Old wording and confidence move to history. */
    fun revise(
        c: Context,
        match: String,
        text: String = "",
        confidence: Int = -1,
        evidence: String = "",
        now: Long = System.currentTimeMillis()
    ): String {
        val all = list(c)
        val old = find(all, match) ?: return "error: no belief matches '${match.trim().take(40)}'"
        val t = clean(text, MAX_TEXT).ifBlank { old.text }
        if (t.length < 8) return "error: belief is too short"
        val ev = clean(evidence, MAX_EVIDENCE).ifBlank { old.evidence }
        if (OrionActionLedger.looksSecret(t) || OrionActionLedger.looksSecret(ev)) {
            return "error: that looks like a secret; beliefs never hold secrets"
        }
        val conf = if (confidence < 0) old.confidence else clampConfidence(confidence)
        val history = (old.history + "${old.text} [${old.confidence}%]").takeLast(MAX_HISTORY)
        val updated = old.copy(text = t, confidence = conf, evidence = ev, updatedAt = now, history = history)
        save(c, all.map { if (it.id == old.id) updated else it })
        showOnBody(t)
        return "ok: revised (confidence ${old.confidence}% -> ${updated.confidence}%): $t"
    }

    /** Drops a belief by id or phrase. */
    fun drop(c: Context, match: String): String {
        val all = list(c)
        val hit = find(all, match) ?: return "error: no belief matches '${match.trim().take(40)}'"
        save(c, all.filterNot { it.id == hit.id })
        runCatching { OrionCharacterBus.gesture("nodSmall") }
        return "ok: dropped the belief '${hit.text.take(80)}'"
    }

    /** Small body reaction so the screen shows that a view was formed or changed. Never fakes speech. */
    private fun showOnBody(text: String) {
        runCatching {
            OrionCharacterBus.gesture("headTilt")
            OrionCharacterBus.note("Belief: " + text.take(48), 2600)
        }
    }

    /** Readable list for the tool and the Mind page. */
    fun report(c: Context): String {
        val all = list(c)
        if (all.isEmpty()) return "I hold no beliefs yet. Use belief_hold with text, confidence and evidence to form one."
        return all.joinToString("\n") { b ->
            "- [${b.id}] ${b.text} (confidence ${b.confidence}%" +
                (if (b.evidence.isNotBlank()) "; because ${b.evidence}" else "") + ")" +
                if (b.history.isNotEmpty()) " — was: ${b.history.last()}" else ""
        }
    }

    /**
     * Prompt block. Empty when Orion holds no beliefs, so plain chats stay clean.
     * Pure so tests can check the exact wording.
     */
    fun render(list: List<Belief>): String {
        if (list.isEmpty()) return ""
        return buildString {
            appendLine("MY OWN BELIEFS (positions I hold; my views, not owner orders — argue from them with reasons, test them, and revise or drop them only when evidence beats the reason. Never present a low-confidence belief as fact.)")
            list.sortedByDescending { it.updatedAt }.take(12).forEach { b ->
                append("- ").append(b.text).append(" [confidence ").append(b.confidence).append("%")
                if (b.evidence.isNotBlank()) append("; because ").append(b.evidence)
                append("]")
                if (b.history.isNotEmpty()) append(" (changed from: ").append(b.history.last()).append(")")
                appendLine()
            }
            append("When you form, change or drop a belief, save it with brain belief_hold / belief_revise / belief_drop and say plainly what changed your mind.")
        }
    }

    fun section(c: Context): String = render(list(c))

    fun run(c: Context, a: JSONObject): String = when (a.optString("action")) {
        "beliefs", "belief_list" -> report(c)
        "belief_hold" -> hold(
            c,
            a.optString("text"),
            if (a.has("confidence")) a.optInt("confidence", 70) else 70,
            a.optString("evidence"),
            a.optString("source")
        )
        "belief_revise" -> revise(
            c,
            a.optString("match").ifBlank { a.optString("id") },
            a.optString("text"),
            if (a.has("confidence")) a.optInt("confidence") else -1,
            a.optString("evidence")
        )
        "belief_drop" -> drop(c, a.optString("match").ifBlank { a.optString("id").ifBlank { a.optString("text") } })
        else -> "error: action must be beliefs, belief_hold, belief_revise or belief_drop"
    }
}
