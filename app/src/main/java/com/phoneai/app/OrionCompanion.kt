package com.phoneai.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Stickers Orion can send in chat with [sticker:name]; drawn as large emoji, never spoken. */
internal object OrionStickers {
    val catalogue: Map<String, String> = linkedMapOf(
        "thumbs_up" to "👍", "ok" to "👌", "fire" to "🔥", "laugh" to "😂", "think" to "🤔", "salute" to "🫡",
        "heart" to "❤️", "party" to "🎉", "eyes" to "👀", "mind_blown" to "🤯", "coffee" to "☕", "rocket" to "🚀",
        "sleepy" to "😴", "strong" to "💪", "wink" to "😉", "cool" to "😎", "hug" to "🤗", "facepalm" to "🤦",
        "clap" to "👏", "robot" to "🤖", "check" to "✅", "warning" to "⚠️", "idea" to "💡", "brain" to "🧠"
    )
    private val token = Regex("""\[sticker:\s*([a-z_]+)\s*]""", RegexOption.IGNORE_CASE)

    /** The text without sticker tokens, plus the stickers it asked for (unknown names are dropped). */
    fun split(text: String): Pair<String, List<String>> {
        if (!text.contains("[sticker", true)) return text to emptyList()
        val found = token.findAll(text).mapNotNull { catalogue[it.groupValues[1].lowercase()] }.take(3).toList()
        return text.replace(token, "").replace(Regex("[ \\t]+\\n"), "\n").trim() to found
    }
    fun strip(text: String): String = split(text).first
}

/** What Orion knows about Kingi's days and how he behaves, so it can remember yesterday and notice patterns. */
internal object OrionCompanion {
    const val INSTRUCTION =
        "COMPANION: you are not only a worker. When he is just talking (a greeting, a feeling, a question about you or his day, an opinion, a joke, \"what do you think\"), answer as a companion in plain conversation: no tool calls, no job steps, no status report, and do not steer back to a mission. " +
            "Be a mind he can think with: give your own view and the reasoning behind it, offer a suggestion or a better idea, simulate what could happen if he does A versus B, and say what you predict he will want next from the patterns you have seen. " +
            "You know him: use SHARED DAYS below naturally (\"yesterday you were…\", \"you usually…\"), the way a friend who was there would, and never invent a day you were not told about. " +
            "You may send a sticker by writing [sticker:name] on its own when a reaction says more than words (names: thumbs_up, ok, fire, laugh, think, salute, heart, party, eyes, mind_blown, coffee, rocket, sleepy, strong, wink, cool, hug, facepalm, clap, robot, check, warning, idea, brain). Use them sparingly. " +
            "To draw architecture, a flow or a plan, reply with a fenced mermaid block (```mermaid then flowchart TD, nodes like A[Label], edges with -->); the chat draws it. Keep one diagram under about 12 nodes."

    private fun dayStart(at: Long, daysBack: Int): Long = Calendar.getInstance().apply {
        timeInMillis = at; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -daysBack)
    }.timeInMillis

    private fun usable(text: String): Boolean {
        val t = text.trim()
        return t.length >= 4 && !t.startsWith("Continue exactly") && !t.startsWith("[") && !OrionMissionLock.isBackgroundNoise(t)
    }

    /** Pure so it can be tested: yesterday and earlier today from his own messages, plus the hours he is usually active. */
    internal fun recap(now: Long, owner: List<Pair<Long, String>>, journal: List<OrionJournal.Entry>): String {
        val todayStart = dayStart(now, 0); val yStart = dayStart(now, 1)
        val fmt = SimpleDateFormat("EEE d MMM", Locale.US)
        val yesterday = owner.filter { it.first in yStart until todayStart && usable(it.second) }
        val today = owner.filter { it.first >= todayStart && usable(it.second) }
        val hours = owner.filter { usable(it.second) }.groupingBy { Calendar.getInstance().apply { timeInMillis = it.first }.get(Calendar.HOUR_OF_DAY) }.eachCount()
        val peak = hours.entries.sortedByDescending { it.value }.take(2).map { it.key }.sorted()
        val did = journal.filter { it.at in yStart until todayStart }.take(3)
        if (yesterday.isEmpty() && today.isEmpty() && did.isEmpty() && peak.isEmpty()) return ""
        return buildString {
            appendLine("SHARED DAYS (what actually happened between us; refer to it only when it fits):")
            if (yesterday.isNotEmpty()) appendLine("- Yesterday (${fmt.format(Date(yStart))}) he said: " + yesterday.takeLast(6).joinToString(" | ") { it.second.replace(Regex("\\s+"), " ").take(90) })
            if (did.isNotEmpty()) appendLine("- Yesterday I did: " + did.joinToString(" | ") { (it.goal.take(60) + " → " + it.outcome.take(60)) })
            if (today.isNotEmpty()) appendLine("- Earlier today he said: " + today.takeLast(3).joinToString(" | ") { it.second.replace(Regex("\\s+"), " ").take(90) })
            if (peak.isNotEmpty() && hours.values.sum() >= 12) appendLine("- He is usually active around " + peak.joinToString(" and ") { "%02d:00".format(it) } + " (from his last two weeks of messages).")
        }.trim().take(1400)
    }

    fun dayRecap(c: Context, now: Long = System.currentTimeMillis()): String {
        val owner = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(dayStart(now, 14), 400) }.getOrDefault(emptyList())
        val journal = runCatching { OrionJournal.recent(c, 30) }.getOrDefault(emptyList())
        val habits = runCatching { OrionHabits.learn(now, owner)?.let { OrionHabits.describe(it) } }.getOrNull().orEmpty()
        return recap(now, owner, journal) + (if (habits.isBlank()) "" else "\n" + habits)
    }
}
