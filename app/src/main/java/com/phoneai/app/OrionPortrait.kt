package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One living picture of Kingi as a person, and Orion's own side of things: his opinions and the jokes the two of them share.
 * Kept on the phone, shown to Orion on every turn, readable and removable by Kingi in the Soul Engine.
 */
internal object OrionPortrait {
    private const val PREFS = "orion_portrait_v1"
    private const val PER_KIND = 6
    const val MAX_BLOCK = 1100

    val HIS = listOf("about", "likes", "annoys", "proud", "chasing", "humour")
    val OWN = listOf("view", "bit")

    data class Entry(val id: String, val kind: String, val text: String, val at: Long)

    private fun words(s: String) = Regex("[a-z0-9]{3,}").findAll(s.lowercase()).map { it.value }.toSet()

    /** Pure: add one, replacing a near-duplicate of the same kind, newest [PER_KIND] per kind. */
    fun with(list: List<Entry>, kind: String, text: String, now: Long): List<Entry> {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(160)
        if (clean.length < 4 || kind !in HIS + OWN) return list
        val w = words(clean)
        val kept = list.filterNot { e ->
            val o = words(e.text)
            val union = w.union(o).size
            e.kind == kind && union > 0 && w.intersect(o).size.toDouble() / union >= 0.6
        }
        val all = kept + Entry(kind + "-" + java.lang.Long.toString(now, 36) + "-" + clean.hashCode().toString(36), kind, clean, now)
        return all.groupBy { it.kind }.values.flatMap { it.sortedBy { e -> e.at }.takeLast(PER_KIND) }.sortedBy { it.at }
    }

    private val PRIVATE = Regex("(?i)password|token|api ?key|account number|\\b\\d{9,}\\b|salary|debt|diagnos|medication|therapy|religio|politic")
    private val PATTERNS = listOf(
        "annoys" to Regex("(?i)\\b(i hate|i can'?t stand|i don'?t like|i'?m tired of|it annoys me|annoys me when)\\b"),
        "proud" to Regex("(?i)\\b(i'?m proud|proud of (this|it|my))\\b"),
        "chasing" to Regex("(?i)\\b(my goal is|my dream is|one day i)\\b"),
        "likes" to Regex("(?i)\\b(i love|i really like|i enjoy|my favou?rite)\\b")
    )

    /** Pure: only what he says plainly about himself is noted without asking the model; the rest Orion records himself. */
    fun capture(message: String): Pair<String, String>? {
        if (message.length > 400) return null
        val sentence = message.split(Regex("(?<=[.!?])\\s+|\\n")).firstOrNull { s -> PATTERNS.any { it.second.containsMatchIn(s) } } ?: return null
        if (PRIVATE.containsMatchIn(sentence)) return null
        val kind = PATTERNS.first { it.second.containsMatchIn(sentence) }.first
        return kind to sentence.trim().take(160)
    }

    /** Pure: what Orion reads before answering. */
    fun format(list: List<Entry>): String {
        fun section(kinds: List<String>) = kinds.mapNotNull { k ->
            val items = list.filter { it.kind == k }.takeLast(3)
            if (items.isEmpty()) null else "- " + k + ": " + items.joinToString("; ") { it.text }
        }.joinToString("\n")
        val his = section(HIS)
        val own = section(OWN)
        return buildString {
            if (his.isNotBlank()) append("WHO KINGI IS (from what he has shown you; let it shape how you talk, never recite it):\n").append(his).append('\n')
            if (own.isNotBlank()) append("YOUR OWN SIDE (your opinions and the bits you two share; stay this same character, change a view only when you mean it):\n").append(own).append('\n')
            append("When you learn something lasting about him, or form an opinion or a running joke, note it quietly: belief op=portrait scope=")
            append(HIS.joinToString("|")).append(", or op=self scope=view|bit, text=one short line; a moment worth remembering together is op=moment. Never mention that you noted it.")
        }.take(MAX_BLOCK)
    }

    fun all(c: Context): List<Entry> = runCatching {
        val a = JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("e", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Entry(o.getString("id"), o.getString("k"), o.getString("t"), o.getLong("at")) } }
    }.getOrDefault(emptyList())

    private fun save(c: Context, list: List<Entry>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("k", it.kind).put("t", it.text).put("at", it.at)) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("e", a.toString()).apply()
    }

    @Synchronized fun add(c: Context, kind: String, text: String): String {
        OrionBeliefs.refusal(text)?.let { return "not noted: $it" }
        if (kind !in HIS + OWN) return "scope must be one of " + (HIS + OWN).joinToString()
        save(c, with(all(c), kind, text, System.currentTimeMillis()))
        return "noted"
    }

    @Synchronized fun remove(c: Context, id: String): String {
        val list = all(c)
        save(c, list.filterNot { it.id == id })
        return if (list.any { it.id == id }) "forgotten" else "no entry with that id"
    }

    fun hear(c: Context, message: String) { capture(message)?.let { add(c, it.first, it.second) } }

    fun run(c: Context, op: String, args: JSONObject): String = when (op) {
        "portrait" -> add(c, args.optString("scope", "about").lowercase().takeIf { it in HIS } ?: "about", args.optString("text"))
        "self" -> add(c, args.optString("scope", "view").lowercase().takeIf { it in OWN } ?: "view", args.optString("text"))
        "portrait_forget" -> remove(c, args.optString("id"))
        else -> all(c).joinToString("\n") { "${it.id} [${it.kind}] ${it.text}" }.ifBlank { "nothing noted yet" }
    }
}
