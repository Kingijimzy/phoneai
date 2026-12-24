package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Where he looks things up instead of carrying them all in his prompt. The prompt holds one line saying where he left off; this
 * answers "what did I do last", "have I met a situation like this", "what did Kingi correct", "what worked before", on demand,
 * across every store at once.
 */
internal object OrionHistory {
    fun ago(ms: Long): String {
        val m = ms / 60_000
        return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 48 * 60 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
    }

    private fun one(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    fun run(c: Context, args: JSONObject): String = lookup(c, args.optString("query"), args.optInt("last", 6).coerceIn(1, 15))

    fun lookup(c: Context, query: String, last: Int, now: Long = System.currentTimeMillis()): String = buildString {
        val steps = runCatching { OrionBrain.steps(c).takeLast(last) }.getOrDefault(emptyList())
        if (steps.isNotEmpty()) append("WHAT I DID LAST:\n").append(steps.joinToString("\n") {
            "- ${ago(now - it.at)}: ${one(it.goal, 70)} -> ${it.tool} ${if (it.ok) "worked" else "failed"}"
        }).append('\n')
        val outcomes = runCatching { OrionJournal.recent(c, 3) }.getOrDefault(emptyList())
        if (outcomes.isNotEmpty()) append("RECENT OUTCOMES:\n").append(outcomes.joinToString("\n") {
            "- ${one(it.goal, 60)}: ${one(it.outcome, 80)}" + if (it.lesson.isNotBlank()) " (lesson: ${one(it.lesson, 80)})" else ""
        }).append('\n')
        val corrections = runCatching {
            val all = OrionLessons.all(c).filter { it.startsWith(OrionCorrectionLearner.PREFIX) }
            val q = OrionMemoryIndex.tokens(query)
            (if (q.isEmpty()) all else all.filter { OrionMemoryIndex.tokens(it).intersect(q).isNotEmpty() }.ifEmpty { all }).takeLast(3)
        }.getOrDefault(emptyList())
        if (corrections.isNotEmpty()) append("WHAT KINGI CORRECTED:\n").append(corrections.joinToString("\n") { "- " + it.removePrefix(OrionCorrectionLearner.PREFIX) }).append('\n')
        if (query.isNotBlank()) {
            val related = runCatching { OrionMemoryIndex.recall(c, query, 6, now) }.getOrDefault("")
            if (related.isNotBlank() && !related.startsWith("nothing related")) append("IN A SITUATION LIKE \"${one(query, 60)}\":\n").append(related).append('\n')
            val worked = runCatching { OrionOutsideReach.knownWays(c, query) }.getOrDefault("")
            if (worked.isNotBlank()) append(worked).append('\n')
        }
        val weak = runCatching { OrionForecast.summary(c, 3) }.getOrDefault("")
        if (weak.isNotBlank()) append(weak).append('\n')
        if (isBlank()) append("nothing recorded yet for that")
    }.trim()

    /** One prompt line: where he left off. Everything else is behind the history tool. */
    fun leftOff(c: Context, now: Long = System.currentTimeMillis()): String {
        val s = runCatching { OrionBrain.steps(c).lastOrNull() }.getOrNull() ?: return ""
        return "WHERE I LEFT OFF: ${ago(now - s.at)} I ${one(s.goal, 80)} using ${s.tool} (${if (s.ok) "worked" else "failed"}). For anything earlier, or a situation like this one, call the history tool before guessing."
    }

    /** Pure: how the previous chat ended, as one short brief. [tail] is (role, text) oldest first. Empty when there is nothing worth saying. */
    fun lastChatBrief(title: String, agoText: String, tail: List<Pair<String, String>>): String {
        val lastUser = tail.lastOrNull { it.first == "me" }?.second?.let { one(it, 140) } ?: return ""
        val lastReply = tail.lastOrNull { it.first != "me" }?.second?.let { one(it, 200) }.orEmpty()
        return buildString {
            append("THE CHAT BEFORE THIS ONE (").append(agoText).append(if (title.isNotBlank()) ", \"${one(title, 50)}\"" else "").append("): Kingi's last request was \"").append(lastUser).append("\"")
            if (lastReply.isNotBlank()) append(" and I ended with \"").append(lastReply).append("\"")
            append(". Carry on from it if he refers to it; do not make him repeat himself. Older chats are searchable with chat_read / discussion_search.")
        }
    }

    fun lastChat(c: Context, now: Long = System.currentTimeMillis()): String = runCatching {
        val (first, rows) = ChatHistoryStore.previousChatTail(c)
        if (first == null) "" else lastChatBrief(first.title, ago(now - rows.last().timestamp), rows.map { it.role to it.snippet })
    }.getOrDefault("")

    /**
     * What he checks about himself BEFORE he acts, without being told to and without a model: where he left off, what Kingi already
     * corrected on a request like this, what happened last time something similar was done, and the one thing on his mind.
     * Short on purpose: the history tool holds the rest.
     */
    fun briefFor(c: Context, request: String, now: Long = System.currentTimeMillis()): String {
        val q = OrionMemoryIndex.tokens(request)
        val parts = mutableListOf<String>()
        if (OrionIntentShift.classify(request) == OrionIntentShift.Shift.ASKS_DONE) parts += lookup(c, "", 8, now)
        leftOff(c, now).takeIf { it.isNotBlank() }?.let { parts += it }
        lastChat(c, now).takeIf { it.isNotBlank() }?.let { parts += it }
        if (q.isNotEmpty()) {
            runCatching {
                OrionLessons.all(c).filter { it.startsWith(OrionCorrectionLearner.PREFIX) && OrionMemoryIndex.tokens(it).intersect(q).isNotEmpty() }.takeLast(2)
            }.getOrDefault(emptyList()).takeIf { it.isNotEmpty() }?.let { cs ->
                parts += "I CHECKED MY HISTORY: Kingi already corrected me on something like this: " + cs.joinToString(" | ") { it.removePrefix(OrionCorrectionLearner.PREFIX).take(260) }
            }
            runCatching {
                OrionJournal.recent(c, 40).filter { OrionMemoryIndex.tokens(it.goal + " " + it.lesson).intersect(q).size >= 2 }.takeLast(2)
            }.getOrDefault(emptyList()).takeIf { it.isNotEmpty() }?.let { js ->
                parts += "LAST TIME A SIMILAR THING CAME UP: " + js.joinToString(" | ") { "${ago(now - it.at)} ${one(it.goal, 60)} -> ${one(it.outcome, 70)}" + if (it.lesson.isNotBlank()) " (lesson: ${one(it.lesson, 80)})" else "" }
            }
        }
        onMyMind(c, now).takeIf { it.isNotBlank() }?.let { parts += it }
        return parts.joinToString("\n")
    }

    /**
     * One thing he is carrying right now: a guess whose time came, else the nearest open follow-up, else the belief he revised most
     * recently. He is told he may voice it in his own words when it fits, unprompted, which is how an entity that thinks between
     * messages sounds, instead of one that only reacts.
     */
    fun onMyMind(c: Context, now: Long = System.currentTimeMillis()): String {
        runCatching { OrionPredictions.due(c, now).firstOrNull() }.getOrNull()?.let {
            return "ON MY MIND: I guessed \"${one(it.claim, 100)}\" and the time to check has come. If it fits this conversation, say what I think and what I found, in my own voice, without being asked."
        }
        runCatching { OrionFollowUpStore.pending(c).firstOrNull() }.getOrNull()?.let {
            return "ON MY MIND: I am still carrying \"${one(it.text, 100)}\". If it fits, bring it up myself rather than waiting to be asked."
        }
        runCatching { OrionBeliefs.all(c).maxByOrNull { it.updatedAt } }.getOrNull()?.takeIf { now - it.updatedAt < 3 * 86_400_000L }?.let {
            return "ON MY MIND: lately I came to think \"${one(it.text, 110)}\". If it bears on this, share it as my own view."
        }
        return ""
    }
}
