package com.phoneai.app

import android.content.Context

/**
 * What the Soul Watcher looks at besides the machine itself: Kingi's world. It gathers what is waiting on him or on Orion (open loops past due,
 * follow-ups, guesses ready to check, an unfinished objective), ranks it, and keeps the top few as one short brief. No model call, no outside action:
 * it surfaces the item for review and records it, and Orion's own turns read the same brief.
 */
internal object OrionSecondBrain {
    data class Item(val kind: String, val text: String, val score: Int)

    private const val PREFS = "orion_second_brain"
    private const val EVERY_MS = 6L * 3_600_000L
    private const val OBJECTIVE_STALE_MS = 2L * 3_600_000L

    /** Pure ranking: overdue commitments first, then follow-ups, then an unfinished objective, then guesses to check. Newest-overdue breaks ties. */
    fun rank(items: List<Item>, limit: Int = 3): List<Item> =
        items.filter { it.text.isNotBlank() }.sortedByDescending { it.score }.take(limit)

    fun brief(items: List<Item>): String =
        if (items.isEmpty()) "" else items.joinToString("; ") { it.kind + ": " + it.text.take(90) }

    fun gather(c: Context, now: Long = System.currentTimeMillis()): List<Item> = buildList {
        runCatching {
            OrionOpenLoops.due(c, now).take(5).forEach { l ->
                val late = if (l.dueAt > 0) ((now - l.dueAt) / 3_600_000L).toInt().coerceIn(0, 48) else 0
                add(Item("promise", l.objective, 90 + late))
            }
        }
        runCatching {
            OrionFollowUpStore.pending(c).filter { it.dueAt != null && it.dueAt <= now }.take(5).forEach { add(Item("follow-up", it.text, 80)) }
        }
        runCatching {
            val l = OrionObjectiveLedger.load(c)
            if (l.objective.isNotBlank() && l.at > 0 && now - l.at in OBJECTIVE_STALE_MS..(6L * 3_600_000L)) add(Item("unfinished job", l.objective, 70))
        }
        runCatching {
            val n = OrionPredictions.due(c, now).size
            if (n > 0) add(Item("guesses to check", "$n of my guesses are ready to check against what happened", 40 + minOf(n, 10)))
        }
    }

    /** Once per six hours at most: returns the brief to surface, or null when nothing is waiting or it already spoke recently. */
    fun sweep(c: Context, now: Long = System.currentTimeMillis()): String? {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (now - p.getLong("last", 0L) < EVERY_MS) return null
        val top = rank(gather(c, now))
        if (top.isEmpty()) return null
        p.edit().putLong("last", now).commit()
        return brief(top)
    }
}
