package com.phoneai.app

import android.content.Context

/**
 * The nightly sitting-with-it pass. It reads what really happened (journal of work done or failed, Kingi's own words:
 * corrections and praise, open follow-ups), updates his beliefs with a reason and evidence (forming, strengthening,
 * weakening, dropping), updates "what I know about us", and chooses ONE thing he wants next, which goes into the
 * follow-up store under the usual limits. Analysis is pure and deterministic so it is testable and costs no model call.
 * Its follow-ups go through the existing bounded queue.
 */
internal object OrionSelfReflection {
    data class Finding(val scope: String, val text: String, val confidence: Int, val reason: String, val evidence: List<String>)
    data class Result(val findings: List<Finding>, val corrections: Int, val praise: Int, val verifiedRate: Int?, val want: String)

    private val correction = Regex("""(?i)\b(no[, ]|not that|wrong|i said|again|don'?t|stop|why (did|is|are|does)|still (not|doesn)|didn'?t work|not working|nothing changes?|you (didn'?t|forgot|missed))\b""")
    private val praise = Regex("""(?i)\b(perfect|great|nice|good job|love (it|this)|exactly|thank(s| you)|well done|that works|it works|brilliant|amazing)\b""")
    private val themes: List<Triple<String, Regex, String>> = listOf(
        Triple("speed", Regex("""(?i)\b(slow|delay|wait(ing)?|takes? (too )?long|faster|lag)\b"""), "Kingi hates waiting: the fastest path to a result matters more than a careful preamble"),
        Triple("finish", Regex("""(?i)\b(half|unfinished|finish|not working|still (not|doesn)|nothing changes?|incomplete)\b"""), "Kingi wants things finished and working, not described or half done"),
        Triple("premium", Regex("""(?i)\b(polish|premium|demo|dummy|static|looks? (off|bad|like)|ugly|robot)\b"""), "Kingi wants premium, live, real behaviour; anything static or demo-like disappoints him"),
        Triple("honesty", Regex("""(?i)\b(lie|lied|claimed|fake|pretend|not true|didn'?t (do|actually))\b"""), "Kingi checks my claims: say only what I actually saw work"),
        Triple("possible", Regex("""(?i)\b(not possible|impossible|you can'?t|can'?t be done|give up|doubt)\b"""), "Kingi expects me to find a way; saying impossible before trying lets him down")
    )

    private fun quote(s: String) = s.replace(Regex("\\s+"), " ").trim().take(90)

    /** Pure: what the evidence says. */
    fun analyse(journal: List<OrionJournal.Entry>, ownerMessages: List<String>, openLoopsOlderThanDays3: Int, existing: List<OrionBeliefs.Belief>, failingTools: List<String> = emptyList()): Result {
        val findings = mutableListOf<Finding>()
        val corr = ownerMessages.filter { correction.containsMatchIn(it) }
        val prai = ownerMessages.filter { praise.containsMatchIn(it) }
        val rate = if (journal.size >= 4) journal.count { it.verified } * 100 / journal.size else null
        if (rate != null) {
            val ev = listOf("${journal.count { it.verified }} of ${journal.size} recent runs were verified")
            if (rate < 50) findings += Finding("self", "I tend to call work done before I have seen it work", (100 - rate).coerceIn(55, 90), "most recent runs were not verified", ev)
            else if (rate >= 80) findings += Finding("self", "I verify my work before I report it", rate.coerceAtMost(95), "recent runs were verified", ev)
        }
        for ((_, rx, text) in themes) {
            val hits = ownerMessages.filter { rx.containsMatchIn(it) }
            if (hits.size >= 2) findings += Finding("us", text, (50 + 10 * hits.size).coerceAtMost(92), "he said so ${hits.size} times lately", hits.takeLast(3).map(::quote))
        }
        if (prai.size >= 2 && prai.size >= corr.size) findings += Finding("us", "My recent way of working is landing well with Kingi; keep it", 60 + minOf(25, prai.size * 5), "${prai.size} praise vs ${corr.size} corrections lately", prai.takeLast(2).map(::quote))
        if (openLoopsOlderThanDays3 >= 3) findings += Finding("self", "I leave follow-ups hanging; close or drop them", 60, "$openLoopsOlderThanDays3 follow-ups are older than 3 days", emptyList())
        val failedRecent = journal.firstOrNull { !it.verified && it.goal.isNotBlank() && !it.goal.startsWith("self-correction") && !it.goal.startsWith("nightly") }
        val weakestUs = existing.filter { it.scope == "us" && it.confidence in 35..59 }.minByOrNull { it.confidence }
        val want = when {
            failedRecent != null -> "Fix: revisit '${failedRecent.goal.take(70)}' (${failedRecent.outcome.take(60)}) and finish it verified"
            failingTools.isNotEmpty() -> "Extend: I found a gap myself, '${failingTools.first().take(40)}' keeps failing; write and test one extension or helper (extension_create) that removes it, then activate it"
            weakestUs != null -> "Ask Kingi: is it true that ${weakestUs.text.take(110)}?"
            findings.any { it.text.contains("waiting") } -> "Idea: find one step in my own flow that makes Kingi wait and remove it"
            findings.any { it.text.contains("premium") } -> "Idea: look at one screen or behaviour of mine that feels static and make it live"
            else -> "Idea: test one of my own abilities end to end and record what I learn"
        }
        return Result(findings, corr.size, prai.size, rate, want)
    }

    /** Applies findings to the belief store: form/strengthen; weaken and eventually drop automatic beliefs with no support. */
    fun applyBeliefs(c: Context, r: Result, now: Long) {
        val supported = mutableSetOf<String>()
        for (f in r.findings) {
            OrionBeliefs.form(c, f.scope, f.text, f.confidence, f.reason, f.evidence, source = "auto", now = now)
            supported += f.text.lowercase()
        }
        for (b in OrionBeliefs.all(c)) {
            if (b.source != "auto" || b.text.lowercase() in supported || now - b.updatedAt < 2 * 86_400_000L) continue
            val next = b.confidence - 8
            if (next < 25) OrionBeliefs.drop(c, b.id, "no evidence for it in my recent reviews", now)
            else OrionBeliefs.revise(c, b.id, next, "no fresh evidence; holding it more loosely", emptyList(), now)
        }
    }

    /** Runs the whole pass once. Never throws. */
    fun run(c: Context, now: Long = System.currentTimeMillis()): String = runCatching {
        val journal = OrionJournal.recent(c, 30)
        val msgs = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(now - 3 * 86_400_000L, 120).map { it.second } }.getOrDefault(emptyList())
        val stale = OrionFollowUpStore.pending(c).count { now - it.createdAt > 3 * 86_400_000L }
        OrionPredictions.expireStale(c, now)
        val failing = OrionLessons.all(c).mapNotNull { Regex("""^RULE: '([^']+)' has failed""").find(it)?.groupValues?.get(1) }.distinct()
        val looped = OrionToolGuard.loopedTools()
        if (looped.isNotEmpty()) OrionBeliefs.form(c, "self", "I get stuck repeating the same call (${looped.keys.take(3).joinToString(", ")}); after one repeat I change the approach", 70,
            "the repeat guard fired ${looped.values.sum()} time(s) since I started", looped.entries.take(3).map { "${it.key} x${it.value}" }, source = "auto", now = now)
        val degraded = runCatching { OrionSelfModel.degraded(c).map { it.tool } }.getOrDefault(emptyList())
        val r = analyse(journal, msgs, stale, OrionBeliefs.all(c), (failing + degraded).distinct())
        applyBeliefs(c, r, now)
        val mood = runCatching { OrionInnerLife.mood(c, now).label }.getOrDefault("calm")
        val prefix = r.want.substringBefore(":")
        val dup = OrionFollowUpStore.pending(c).any { it.text.startsWith("Reflection $prefix") || it.text.contains(r.want.take(40)) }
        if (!dup) OrionFollowUpStore.add(c, "Reflection " + r.want, dueAt = now)
        val dueGuesses = OrionPredictions.due(c, now)
        if (dueGuesses.isNotEmpty() && OrionFollowUpStore.pending(c).none { it.text.startsWith("Check my guesses") })
            OrionFollowUpStore.add(c, "Check my guesses: " + dueGuesses.take(2).joinToString("; ") { "${it.id} ${it.claim.take(60)}" } + " (verify with a tool, then predict resolve)", dueAt = now)
        val line = "mood $mood; ${r.corrections} corrections and ${r.praise} praise in his last messages" +
            (r.verifiedRate?.let { "; $it% of my runs verified" } ?: "") + "; next I want: " + r.want.take(120)
        OrionBeliefs.setReflection(c, line)
        val today = java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(now))
        if (OrionStory.recent(c, 1).none { it.second.startsWith("$today:") })
            OrionStory.write(c, "Felt $mood. ${r.corrections} corrections, ${r.praise} praise from him. " + (r.verifiedRate?.let { "$it% of my runs verified. " } ?: "") + "Next: " + r.want.take(110), now)
        "self-reflection (${r.findings.size} finding(s))"
    }.getOrDefault("")
}
