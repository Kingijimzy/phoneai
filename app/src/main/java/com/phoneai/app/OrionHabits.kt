package com.phoneai.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Habits computed from what Kingi actually said and when, never guessed. Pure so it can be tested. */
internal object OrionHabits {
    data class Profile(
        val messages: Int,
        val daysSeen: Int,
        val typicalStartHour: Int?,
        val peakHours: List<Int>,
        val busiestWeekday: Int?,
        val topTopics: List<String>,
        val likelyNow: String
    )

    private val stop = setOf(
        "the", "and", "for", "that", "this", "with", "have", "from", "your", "you", "can", "make", "just", "what", "when", "why", "how",
        "not", "but", "are", "was", "orion", "please", "want", "like", "also", "all", "now", "still", "more", "its", "it's", "dont", "don't",
        "should", "would", "could", "about", "into", "than", "then", "them", "they", "there", "will", "does", "did", "get", "got", "his",
        "him", "her", "one", "out", "any", "some", "too", "very", "well", "much", "need", "fix", "push", "yes", "okay"
    )

    private fun cal(at: Long) = Calendar.getInstance().apply { timeInMillis = at }

    fun learn(now: Long, owner: List<Pair<Long, String>>): Profile? {
        val msgs = owner.filter { it.second.trim().length >= 4 && !it.second.startsWith("Continue exactly") && !it.second.startsWith("[") }
        if (msgs.size < 12) return null
        val byDay = msgs.groupBy { cal(it.first).let { c -> c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR) } }
        val firstHours = byDay.values.map { cal(it.minOf { m -> m.first }).get(Calendar.HOUR_OF_DAY) }.sorted()
        val start = if (firstHours.size >= 3) firstHours[firstHours.size / 2] else null
        val hours = msgs.groupingBy { cal(it.first).get(Calendar.HOUR_OF_DAY) }.eachCount()
        val peak = hours.entries.sortedByDescending { it.value }.take(2).map { it.key }.sorted()
        val weekday = msgs.groupingBy { cal(it.first).get(Calendar.DAY_OF_WEEK) }.eachCount().maxByOrNull { it.value }?.key
        val words = msgs.flatMap { Regex("[a-zA-Z][a-zA-Z']{3,}").findAll(it.second.lowercase()).map { m -> m.value }.toList().distinct() }
            .filter { it !in stop }
        val topics = words.groupingBy { it }.eachCount().filter { it.value >= 3 }.entries.sortedByDescending { it.value }.take(5).map { it.key }
        val nowHour = cal(now).get(Calendar.HOUR_OF_DAY)
        val nowShare = (hours[nowHour] ?: 0).toDouble() / msgs.size
        val likely = when {
            nowShare >= 0.12 -> "This is one of his busiest hours: expect him to message soon."
            nowShare <= 0.01 && nowHour in 0..5 -> "He is rarely up at this hour; keep anything non-urgent for later."
            else -> ""
        }
        return Profile(msgs.size, byDay.size, start, peak, weekday, topics, likely)
    }

    fun describe(p: Profile): String = buildString {
        val days = arrayOf("", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        append("HABITS (computed from ${p.messages} of his messages over ${p.daysSeen} days): ")
        val parts = ArrayList<String>()
        p.typicalStartHour?.let { parts.add("usually first writes around %02d:00".format(it)) }
        if (p.peakHours.isNotEmpty()) parts.add("most active " + p.peakHours.joinToString(" and ") { "%02d:00".format(it) })
        p.busiestWeekday?.let { parts.add("busiest on ${days[it]}s") }
        if (p.topTopics.isNotEmpty()) parts.add("keeps returning to: " + p.topTopics.joinToString(", "))
        append(parts.joinToString("; ")).append('.')
        if (p.likelyNow.isNotBlank()) append(' ').append(p.likelyNow)
    }

    /** On-demand memory by date words: "yesterday", "today", "2 days ago", "last week". Null when the query has none. */
    fun window(query: String, now: Long): Pair<Long, Long>? {
        val q = query.lowercase()
        fun day(back: Int) = cal(now).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -back)
        }.timeInMillis
        val ago = Regex("(\\d+)\\s+days?\\s+ago").find(q)?.groupValues?.get(1)?.toIntOrNull()
        return when {
            q.contains("yesterday") -> day(1) to day(0)
            ago != null && ago in 1..60 -> day(ago) to day(ago - 1)
            q.contains("today") || q.contains("this morning") || q.contains("earlier") -> day(0) to now + 1
            q.contains("last week") || q.contains("this week") -> day(7) to now + 1
            else -> null
        }
    }

    fun timeRecall(c: Context, query: String, now: Long = System.currentTimeMillis()): String? {
        val (from, to) = window(query, now) ?: return null
        val owner = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(from, 300) }.getOrDefault(emptyList())
            .filter { it.first < to && it.second.trim().length >= 4 && !it.second.startsWith("Continue exactly") && !it.second.startsWith("[") }
        val journal = runCatching { OrionJournal.recent(c, 60) }.getOrDefault(emptyList()).filter { it.at in from until to }
        return format(from, owner, journal)
    }

    internal fun format(from: Long, owner: List<Pair<Long, String>>, journal: List<OrionJournal.Entry>): String {
        if (owner.isEmpty() && journal.isEmpty()) return "nothing recorded for that time"
        val t = SimpleDateFormat("EEE HH:mm", Locale.US)
        return buildString {
            appendLine("From ${SimpleDateFormat("EEE d MMM", Locale.US).format(Date(from))}:")
            owner.takeLast(25).forEach { appendLine("he (${t.format(Date(it.first))}): " + it.second.replace(Regex("\\s+"), " ").take(160)) }
            journal.take(10).forEach { appendLine("I did (${t.format(Date(it.at))}): ${it.goal.take(80)} → ${it.outcome.take(80)}") }
        }.trim()
    }
}
