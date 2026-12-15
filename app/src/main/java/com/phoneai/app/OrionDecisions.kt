package com.phoneai.app

import android.content.Context

/** Orion's decisions shown live in its own thought stream, so Kingi sees how it chose, not only what it did. */
internal object OrionDecisions {
    fun line(kind: String, text: String): String = "◆ ${kind.uppercase()}: ${text.replace(Regex("\\s+"), " ").trim().take(160)}\n"

    /** Set while a run is active so the ongoing "working" notice can follow the latest decision. */
    @Volatile var onSay: ((String) -> Unit)? = null

    fun say(kind: String, text: String) {
        if (text.isBlank()) return
        runCatching { onSay?.invoke(text.replace(Regex("\\s+"), " ").trim()) }
        runCatching { OrionThoughts.append(line(kind, text)) }
        OrionOwnLog.recordAttached(kind, text)
    }
}

/** Several things pending: Orion ranks them itself (due, promised to Kingi, oldest) and says why. Pure so it is tested. */
internal object OrionPriority {
    data class Ranked(val loop: OrionOpenLoops.Loop, val score: Double, val why: String)

    fun rank(loops: List<OrionOpenLoops.Loop>, now: Long): List<Ranked> = loops.map { l ->
        var score = 0.0
        val why = ArrayList<String>()
        if (l.dueAt in 1..now) { score += 3.0; why.add("overdue") }
        else if (l.dueAt > now && l.dueAt - now < 2 * 3_600_000L) { score += 2.0; why.add("due within 2h") }
        if (l.source == "promise" || l.source == "owner") { score += 1.5; why.add("promised to Kingi") }
        val days = ((now - l.createdAt).coerceAtLeast(0L) / 86_400_000.0).coerceAtMost(5.0)
        if (days >= 1.0) { score += days * 0.3; why.add("waiting ${days.toInt()}d") }
        if (l.status == "claimed") { score += 0.5; why.add("already started") }
        Ranked(l, score, why.joinToString(", ").ifBlank { "no pressure" })
    }.sortedByDescending { it.score }

    fun describe(r: List<Ranked>): String {
        if (r.size < 2) return ""
        return "OBJECTIVES (ranked by me; work the first unless Kingi says otherwise, and say why in your THOUGHT):\n" +
            r.take(5).mapIndexed { i, x -> "${i + 1}) ${x.loop.objective.take(90)} — ${x.why}" }.joinToString("\n")
    }

    fun block(c: Context, now: Long = System.currentTimeMillis()): String =
        runCatching { describe(rank(OrionOpenLoops.pending(c), now)) }.getOrDefault("")
}
