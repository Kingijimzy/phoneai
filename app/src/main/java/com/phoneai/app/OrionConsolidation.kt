package com.phoneai.app

import android.content.Context

/** The idle "sleep" step: tidy what piled up while awake. Runs from the hourly worker, never blocks a chat. */
internal object OrionConsolidation {
    private const val MIN_REPEATS = 2

    /** Pure: corrections that say nearly the same thing more than once are one standing rule, not two notes. Returns the repeated texts. */
    fun repeatedCorrections(corrections: List<String>): List<String> {
        val toks = corrections.map { OrionMemoryIndex.tokens(it) }
        val out = LinkedHashSet<String>()
        for (i in corrections.indices) {
            val same = toks.indices.count { j -> j != i && toks[i].isNotEmpty() && toks[i].intersect(toks[j]).size * 2 >= minOf(toks[i].size, toks[j].size).coerceAtLeast(1) && toks[i].intersect(toks[j]).size >= 3 }
            if (same + 1 >= MIN_REPEATS) out += corrections[i]
        }
        return out.toList()
    }

    fun run(c: Context, now: Long = System.currentTimeMillis()): Int {
        var did = 0
        runCatching { OrionPredictions.expireStale(c, now); did++ }
        runCatching { OrionSelfState.age(c, now); did++ }
        runCatching {
            val corr = OrionLessons.all(c).filter { it.startsWith(OrionCorrectionLearner.PREFIX) }.map { it.removePrefix(OrionCorrectionLearner.PREFIX) }
            repeatedCorrections(corr).take(2).forEach {
                OrionBeliefs.form(c, "us", "Standing rule from repeated corrections: " + it.take(150), 80, "Kingi corrected this more than once", listOf("repeated correction"), "consolidation", now); did++
            }
        }
        return did
    }
}
