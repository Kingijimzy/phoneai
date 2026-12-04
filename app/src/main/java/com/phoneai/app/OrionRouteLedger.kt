package com.phoneai.app

import android.content.Context

/**
 * What Orion actually knows about his own hands.
 *
 * The device has always been recording outcomes — click_text at 1 success in 43, open_app 5 in 27,
 * shell with 129 failures — but nothing ever read those numbers back before choosing a route. Orion
 * therefore kept "knowing a lot and doing little": plenty of ability, no reliability awareness.
 *
 * This turns the record into three lists he can act on and one compact prompt block, plus the same
 * treatment for models: which provider/model has actually performed, scored from measured rounds
 * rather than reputation.
 *
 * Pure functions over maps: no storage, no model calls, cheap to test.
 */
internal object OrionRouteLedger {

    /** Below this, a route has not been tried enough to judge. */
    const val MIN_ATTEMPTS = 3
    /** At or above this success ratio a route is worth trusting. */
    const val RELIABLE_RATIO = 0.75
    /** At or below this a route is a known bad bet. */
    const val UNRELIABLE_RATIO = 0.35

    enum class Grade { RELIABLE, MIXED, UNRELIABLE, UNPROVEN }

    data class Row(val tool: String, val ok: Int, val fail: Int, val grade: Grade) {
        val attempts: Int get() = ok + fail
        val ratio: Double get() = if (attempts == 0) 0.0 else ok.toDouble() / attempts
        val percent: Int get() = (ratio * 100).toInt()
    }

    fun grade(ok: Int, fail: Int): Grade {
        val n = ok + fail
        if (n < MIN_ATTEMPTS) return Grade.UNPROVEN
        val r = ok.toDouble() / n
        return when {
            r >= RELIABLE_RATIO -> Grade.RELIABLE
            r <= UNRELIABLE_RATIO -> Grade.UNRELIABLE
            else -> Grade.MIXED
        }
    }

    fun rows(all: Map<String, OrionToolHealth.Stat>): List<Row> =
        all.entries.map { (tool, s) -> Row(tool, s.ok, s.fail, grade(s.ok, s.fail)) }
            .filter { it.attempts > 0 }
            .sortedWith(compareBy({ it.grade.ordinal }, { -it.attempts }))

    fun reliable(all: Map<String, OrionToolHealth.Stat>): List<Row> =
        rows(all).filter { it.grade == Grade.RELIABLE }.sortedByDescending { it.ratio }.take(8)

    fun unreliable(all: Map<String, OrionToolHealth.Stat>): List<Row> =
        rows(all).filter { it.grade == Grade.UNRELIABLE }.sortedByDescending { it.attempts }.take(6)

    /** The one question worth asking before a call: has this ever worked here? */
    fun warningFor(all: Map<String, OrionToolHealth.Stat>, tool: String): String? {
        val s = all[tool] ?: return null
        val row = Row(tool, s.ok, s.fail, grade(s.ok, s.fail))
        if (row.grade != Grade.UNRELIABLE) return null
        return "ROUTE LEDGER: $tool has succeeded ${row.ok} time${if (row.ok == 1) "" else "s"} out of ${row.attempts} " +
            "on this device (${row.percent}%). This is a known bad bet — pick a different route, or if none " +
            "exists say plainly which capability is missing instead of retrying it."
    }

    /**
     * The small block appended to the system prompt. Empty until there is real evidence.
     *
     * [registered] is how many tools the registry advertises; it is passed in because this object measures
     * outcomes and must not reach into the registry itself. When it is 0 the never-run line is omitted.
     */
    fun promptBlock(all: Map<String, OrionToolHealth.Stat>, registered: Int = 0): String {
        val good = reliable(all)
        val bad = unreliable(all)
        val lines = ArrayList<String>()
        if (good.isNotEmpty()) lines += "RELIABLE (has worked here): " + good.joinToString(", ") { "${it.tool} ${it.percent}% of ${it.attempts}" }
        if (bad.isNotEmpty()) lines += "UNRELIABLE (mostly fails here): " + bad.joinToString(", ") { "${it.tool} ${it.percent}% of ${it.attempts}" }
        val unproven = rows(all).filter { it.grade == Grade.UNPROVEN }.take(3)
        if (unproven.isNotEmpty()) lines += "UNPROVEN (tried, no verdict yet): " +
            unproven.joinToString(", ") { "${it.tool} ${it.ok}/${it.attempts}" }
        // Registered is not the same as demonstrated. Tools that appear in the registry but have never
        // once been attempted were invisible here, so "I have 246 tools" read as capability while 126 of
        // them had never had a successful run. Naming the count keeps the two ideas apart.
        val attempted = all.keys.filter { (all[it]?.ok ?: 0) + (all[it]?.fail ?: 0) > 0 }
        val never = registered - attempted.size
        if (never > 0) lines += "NEVER RUN HERE: $never registered tool${if (never == 1) "" else "s"} " +
            "(${attempted.count { (all[it]?.ok ?: 0) > 0 }} have succeeded at least once). Being registered " +
            "is not evidence that a tool works — do not describe one as available on that basis alone."
        lines += "RULE: choose RELIABLE routes first. For an UNRELIABLE route, do not repeat the same call — " +
            "change route, or report the missing capability as the blocker. These are your own measured outcomes, not a policy."
        // Silence only when there is genuinely nothing to report: no outcomes, no unproven routes and no
        // registry to compare against. Checking the inputs instead of the built lines was a bug — an
        // UNPROVEN row appeared in neither good nor bad, so the block returned empty and hid it.
        if (good.isEmpty() && bad.isEmpty() && unproven.isEmpty() && never <= 0) return ""
        return "\nWHAT I KNOW ABOUT MY OWN ROUTES (measured on this device)\n" + lines.joinToString("\n") { "- $it" }
    }

    fun section(context: Context): String = promptBlock(OrionToolHealth.snapshot(context))

    /** Same block, with the registry size supplied so never-attempted tools are counted rather than hidden. */
    fun section(context: Context, registered: Int): String =
        promptBlock(OrionToolHealth.snapshot(context), registered)

    // ---- models ----------------------------------------------------------

    data class Scored(val provider: String, val model: String, val quality: Double?, val samples: Int) {
        val label: String get() = if (provider.isBlank()) model else model
        val percent: String get() = quality?.let { "${(it * 100).toInt()}%" } ?: "unmeasured"
    }

    /**
     * Rank the models this device has actually run, by mean measured quality across dimensions.
     * Unmeasured models sort last with a null score rather than an invented one.
     */
    fun scored(profiles: Map<String, Map<OrionModelRegistry.Dim, OrionModelRegistry.Stat>>): List<Scored> {
        val out = ArrayList<Scored>()
        for ((key, dims) in profiles) {
            val parts = key.split("|")
            val provider = parts.getOrElse(0) { "" }
            val model = parts.getOrElse(1) { key }
            val samples = dims.values.sumOf { it.n }
            val mean = dims.entries.filter { it.key != OrionModelRegistry.Dim.FIRST_TOKEN }
                .map { it.value.mean }.takeIf { it.isNotEmpty() }?.average()
            out += Scored(provider, model, mean, samples)
        }
        return out.sortedWith(compareByDescending<Scored> { it.quality ?: -1.0 }.thenByDescending { it.samples })
    }

    /** Best measured model, or null when nothing has enough evidence. */
    fun best(profiles: Map<String, Map<OrionModelRegistry.Dim, OrionModelRegistry.Stat>>, minSamples: Int = 3): Scored? =
        scored(profiles).firstOrNull { (it.quality != null) && it.samples >= minSamples }

    fun modelBlock(profiles: Map<String, Map<OrionModelRegistry.Dim, OrionModelRegistry.Stat>>): String {
        val ranked = scored(profiles).filter { it.quality != null && it.samples >= MIN_ATTEMPTS }.take(4)
        if (ranked.isEmpty()) return ""
        val best = ranked.first()
        return "\nMODEL STANDINGS (measured from your own rounds)\n" +
            ranked.joinToString("\n") { "- ${it.model}: quality ${it.percent} over ${it.samples} samples" } +
            "\nBest measured for this device: ${best.model} (${best.percent}). If the current model is measurably " +
            "worse at tool calling, say so instead of quietly struggling."
    }
}