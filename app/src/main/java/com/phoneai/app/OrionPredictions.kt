package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Guesses he saves BEFORE the outcome ("this fix will pass", "he will be busy at 9"), and checks later. Being proven
 * wrong is how a judgement becomes real: wrong guesses become lessons, and the hit rate becomes a belief about himself.
 * App-private and bounded. A prediction is a record, never a permission.
 */
internal object OrionPredictions {
    private const val FILE = "orion_predictions.json"
    private const val MAX = 60
    private val lock = Any()

    data class Prediction(val id: String, val claim: String, val basis: String, val madeAt: Long, val checkAt: Long, val outcome: String, val note: String)

    private fun file(c: Context) = File(c.filesDir, FILE)

    private fun read(c: Context): MutableList<Prediction> = runCatching {
        val arr = JSONArray(file(c).takeIf { it.exists() }?.readText() ?: "[]")
        (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            Prediction(it.getString("id"), it.getString("claim"), it.optString("basis"), it.optLong("madeAt"), it.optLong("checkAt"), it.optString("outcome"), it.optString("note"))
        }.toMutableList()
    }.getOrDefault(mutableListOf())

    private fun write(c: Context, l: List<Prediction>) {
        file(c).writeText(JSONArray(l.takeLast(MAX).map {
            JSONObject().put("id", it.id).put("claim", it.claim).put("basis", it.basis).put("madeAt", it.madeAt).put("checkAt", it.checkAt).put("outcome", it.outcome).put("note", it.note)
        }).toString())
    }

    fun all(c: Context): List<Prediction> = synchronized(lock) { read(c) }

    fun save(c: Context, claim: String, basis: String, dueMinutes: Long, now: Long = System.currentTimeMillis()): String {
        OrionBeliefs.refusal(claim)?.let { return "not stored: $it" }
        return synchronized(lock) {
            val l = read(c)
            val p = Prediction(java.util.UUID.randomUUID().toString().take(8), claim.trim().take(200), basis.trim().take(160), now, now + dueMinutes.coerceIn(1, 60L * 24 * 60) * 60_000L, "", "")
            l += p; write(c, l); "saved guess ${p.id}: ${p.claim}"
        }
    }

    /** outcome: right | wrong | unknown. Wrong guesses become a lesson; hit rate updates a belief. */
    fun resolve(c: Context, id: String, outcome: String, note: String, now: Long = System.currentTimeMillis()): String {
        val o = outcome.trim().lowercase().takeIf { it in setOf("right", "wrong", "unknown") } ?: return "outcome must be right, wrong or unknown"
        val p = synchronized(lock) {
            val l = read(c); val i = l.indexOfFirst { it.id == id }
            if (i < 0) return "no guess with id $id"
            l[i] = l[i].copy(outcome = o, note = note.trim().take(160)); write(c, l); l[i]
        }
        if (o == "wrong") runCatching { OrionLessons.learn(c, "I guessed '${p.claim.take(90)}' and was wrong${if (p.note.isNotBlank()) ": " + p.note.take(80) else ""}. Weigh that kind of guess lower.", now) }
        updateCalibration(c, now)
        return "guess $id marked $o"
    }

    fun due(c: Context, now: Long = System.currentTimeMillis()): List<Prediction> = all(c).filter { it.outcome.isEmpty() && it.checkAt <= now }

    /** Guesses nobody could check for a week close as unknown so they never pile up. */
    fun expireStale(c: Context, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val l = read(c); var changed = false
            for (i in l.indices) if (l[i].outcome.isEmpty() && now - l[i].checkAt > 7 * 86_400_000L) { l[i] = l[i].copy(outcome = "unknown", note = "never checked"); changed = true }
            if (changed) write(c, l)
        }
    }

    fun hitRate(list: List<Prediction>): Pair<Int, Int>? {
        val done = list.filter { it.outcome == "right" || it.outcome == "wrong" }
        return if (done.size >= 3) (done.count { it.outcome == "right" } * 100 / done.size) to done.size else null
    }

    private fun updateCalibration(c: Context, now: Long) {
        val (rate, n) = hitRate(all(c)) ?: return
        val text = if (rate >= 65) "My guesses about outcomes are usually right" else "My guesses about outcomes are often wrong; check before I say"
        OrionBeliefs.all(c).filter { it.source == "calibration" && it.text != text }.forEach { OrionBeliefs.drop(c, it.id, "calibration changed", now) }
        OrionBeliefs.form(c, "self", text, if (rate >= 65) rate else 100 - rate, "$rate% of $n checked guesses were right", listOf("$rate% of $n checked guesses"), source = "calibration", now = now)
    }

    fun run(c: Context, op: String, args: JSONObject): String = when (op.trim().lowercase()) {
        "save", "add" -> save(c, args.optString("claim"), args.optString("basis"), args.optLong("due_minutes", 1440))
        "resolve", "check" -> resolve(c, args.optString("id"), args.optString("outcome"), args.optString("note"))
        else -> all(c).takeLast(15).joinToString("\n") { "${it.id} [${it.outcome.ifEmpty { "open" }}] ${it.claim}" }.ifBlank { "no guesses yet" }
    }

    fun promptBlock(c: Context, now: Long = System.currentTimeMillis()): String = runCatching {
        val d = due(c, now).take(3)
        val rate = hitRate(all(c))
        if (d.isEmpty() && rate == null) return@runCatching ""
        buildString {
            if (rate != null) append("MY HIT RATE on checked guesses: ${rate.first}% of ${rate.second}.")
            if (d.isNotEmpty()) append((if (isEmpty()) "" else "\n") + "GUESSES DUE FOR CHECKING (verify with a tool, then predict op=resolve id outcome=right|wrong note): " + d.joinToString("; ") { "${it.id} '${it.claim}'" })
        }
    }.getOrDefault("")
}
