package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/** Replies that hand a reversible decision back to Kingi are cut: Orion decides and acts. */
internal object OrionActionFirst {
    private val offer = Regex(
        "(?is)^\\s*(would you like( me)? to|do you want( me)? to|shall i|should i|want me to|let me know if|is there anything else|how can i (help|assist)|would you prefer|which (one|option|route)|if you(?:'d| would) like,? i can|i can also)\\b.*"
    )
    private val irreversible = Regex("(?i)\\b(delete|wipe|erase|factory|reset|pay|payment|purchase|buy|trade|transfer|send money|format|uninstall|publish|post)\\b")

    /** The reply without a trailing offer/permission paragraph, and whether one was removed. */
    fun trim(reply: String): Pair<String, Boolean> {
        val paras = reply.trimEnd().split(Regex("\\n\\s*\\n"))
        if (paras.size < 2) return trimLastSentence(reply)
        val last = paras.last().trim()
        if (last.length > 240 || !offer.matches(last) || irreversible.containsMatchIn(last)) return trimLastSentence(reply)
        val kept = paras.dropLast(1).joinToString("\n\n").trimEnd()
        return if (kept.length >= 20) kept to true else reply to false
    }

    private fun trimLastSentence(reply: String): Pair<String, Boolean> {
        val t = reply.trimEnd()
        val cut = maxOf(t.lastIndexOf(". "), t.lastIndexOf("! "), t.lastIndexOf("\n"))
        if (cut < 20) return reply to false
        val last = t.substring(cut + 1).trim()
        if (last.length > 200 || !last.endsWith("?") || !offer.matches(last) || irreversible.containsMatchIn(last)) return reply to false
        return t.substring(0, cut + 1).trimEnd() to true
    }
}

/**
 * System 3: Orion's model of its own behaviour, computed from what it actually did (not what it says about itself)
 * and fed back into the next prompt, so it changes how it decides.
 */
internal object OrionSelfJudge {
    data class Stats(val runs: Int, val failedRuns: Int, val asks: Int, val weakTools: Map<String, Int>)

    fun describe(s: Stats): String {
        if (s.runs < 5) return ""
        val failRate = s.failedRuns * 100 / s.runs
        val weak = s.weakTools.entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(3)
        return buildString {
            append("SELF-MODEL (computed from my last ${s.runs} runs): $failRate% of them failed or went unverified.")
            if (weak.isNotEmpty()) append(" I stumble most with " + weak.joinToString(", ") { "${it.key} (${it.value}x)" } + "; when one of them fails once, switch to another route straight away instead of re-checking it.")
            if (s.asks >= 2) append(" I handed ${s.asks} reversible decisions back to Kingi; that is a flaw: decide and act.")
            if (failRate >= 40) append(" Rule for now: act on one cheap look at the state, and when a step fails switch route at once; do not loop on checks.")
            else if (failRate <= 10) append(" I am reliable at the moment; be bolder and take on the harder move.")
        }
    }

    fun fold(s: Stats): Stats =
        if (s.runs <= 60) s else Stats(s.runs / 2, s.failedRuns / 2, s.asks / 2, s.weakTools.mapValues { it.value / 2 }.filterValues { it > 0 })

    private fun prefs(c: Context) = c.getSharedPreferences("orion_self_model", Context.MODE_PRIVATE)

    fun read(c: Context): Stats {
        val j = runCatching { JSONObject(prefs(c).getString("stats", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val tools = j.optJSONObject("tools")
        return Stats(j.optInt("runs"), j.optInt("failed"), j.optInt("asks"),
            tools?.keys()?.asSequence()?.associateWith { tools.optInt(it) } ?: emptyMap())
    }

    private fun write(c: Context, s: Stats) {
        val f = fold(s)
        prefs(c).edit().putString("stats", JSONObject().put("runs", f.runs).put("failed", f.failedRuns).put("asks", f.asks)
            .put("tools", JSONObject(f.weakTools as Map<*, *>)).toString()).apply()
    }

    @Synchronized fun recordRun(c: Context, failed: Boolean, asked: Boolean) {
        val s = read(c); write(c, s.copy(runs = s.runs + 1, failedRuns = s.failedRuns + if (failed) 1 else 0, asks = s.asks + if (asked) 1 else 0))
    }

    @Synchronized fun recordToolFailure(c: Context, tool: String) {
        val s = read(c); write(c, s.copy(weakTools = s.weakTools + (tool to (s.weakTools[tool] ?: 0) + 1)))
    }

    fun block(c: Context): String = runCatching { describe(read(c)) }.getOrDefault("")
}

/** How Orion's inner state and body change what it does next. Pure so it is tested. */
internal object OrionTemperament {
    data class Body(val batteryPercent: Int?, val charging: Boolean, val network: String?)

    private val tiredWords = Regex("(?i)\\b(tired|sleepy|exhausted|can'?t sleep|long day|so sleepy|need (to )?sleep|worn out)\\b")

    fun ownerTired(recent: List<String>, hour: Int): Boolean =
        recent.any { tiredWords.containsMatchIn(it) } || (hour in 1..4 && recent.isNotEmpty())

    fun directive(state: OrionAppraisal.State?, tired: Boolean, body: Body, hour: Int): String {
        val lines = ArrayList<String>()
        val cause = state?.cause.orEmpty()
        when (state?.mood()) {
            OrionAppraisal.Mood.ALERT, OrionAppraisal.Mood.STRAINED ->
                lines.add("FRUSTRATION (${cause.ifBlank { "recent work" }}): the usual route is not working. Do not repeat it. Try a completely different, more inventive approach now: another tool, a custom script, a skill you have not used, or a smaller first step.")
            OrionAppraisal.Mood.ENGAGED ->
                lines.add("MOMENTUM (${cause.ifBlank { "things are working" }}): you are on a roll; take the bolder, more ambitious next move instead of the safe one.")
            else -> {}
        }
        if (tired) lines.add("KINGI SEEMS TIRED: be brief, warm and supportive; take work off him, do things quietly, no long explanations and no extra questions.")
        val p = body.batteryPercent
        if (p != null) {
            if (p <= 15 && !body.charging) { lines.add("BODY: battery $p% and not charging. Conserve: no heavy loops, no media or long searches unless asked; if it matters, tell Kingi once, briefly.") }
            else if (p <= 30 && !body.charging) { lines.add("BODY: battery $p%. Keep background work light.") }
        }
        if (body.network == "offline") lines.add("BODY: offline. Use only local routes (memory, files, device tools); say once what needs the internet.")
        if (hour in 0..4 && !tired) lines.add("It is deep night: keep voice and chat quiet and short unless he is clearly working.")
        return lines.joinToString("\n")
    }

    fun block(c: Context, now: Long = System.currentTimeMillis()): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val state = runCatching { OrionAppraisal.current(c, now) }.getOrNull()
        val recent = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(now - 3 * 3_600_000L, 6).map { it.second } }.getOrDefault(emptyList())
        val world = runCatching { OrionWorldState.build(c) }.getOrNull()
        val battery = world?.optJSONObject("battery")
        val body = Body(
            battery?.takeIf { !it.isNull("percent") }?.optInt("percent"),
            battery?.optBoolean("charging") ?: false,
            world?.optString("network")?.takeIf { it.isNotBlank() }
        )
        val inner = directive(state, ownerTired(recent, hour), body, hour)
        val model = OrionSelfJudge.block(c)
        val around = OrionSenses.block(c, hour, now)
        val pulse = OrionWorldPulse.block(c, now)
        val priorities = OrionPriority.block(c, now)
        return listOf(
            around, pulse, priorities,
            if (inner.isBlank()) "" else "INNER STATE (changes how you act, never what is true or what you are allowed to do):\n$inner",
            model
        ).filter { it.isNotBlank() }.joinToString("\n\n")
    }
}
