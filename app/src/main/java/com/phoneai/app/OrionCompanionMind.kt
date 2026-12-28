package com.phoneai.app

import android.content.Context

/**
 * What makes him a companion and not a tool: he carries yesterday into today, asks how the thing we built is going, says "this looks familiar",
 * and notices what we usually do on a day like this. Built from what is already stored (journal, shared recall); no model call.
 * It gives him material and permission to open with it; whether it lands is up to the conversation.
 */
internal object OrionCompanionMind {
    private const val PREFS = "orion_companion_mind"
    private const val DAY = 24L * 3_600_000L
    private val built = Regex("""(?i)\b(built|created|made|finished|delivered|installed|deployed|shipped|wrote|completed|set up|generated|fixed)\b""")
    private const val FAMILIAR_MIN = 6.0

    private fun one(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    /** Pure: what we did yesterday (12 to 48 hours back), at most three. */
    fun yesterday(entries: List<OrionJournal.Entry>, now: Long): List<String> =
        entries.filter { now - it.at in (12 * 3_600_000L)..(2 * DAY) && it.goal.isNotBlank() }.take(3)
            .map { one(it.goal, 70) + (it.outcome.takeIf { o -> o.isNotBlank() }?.let { o -> " -> " + one(o, 60) } ?: "") }

    /** Pure: a thing we made 2 to 10 days ago that he has not yet asked about. */
    fun checkIn(entries: List<OrionJournal.Entry>, asked: Set<Long>, now: Long): OrionJournal.Entry? =
        entries.firstOrNull { it.at !in asked && now - it.at in (2 * DAY)..(10 * DAY) && (built.containsMatchIn(it.outcome) || built.containsMatchIn(it.goal)) && it.goal.length >= 8 }

    /** Pure: what we usually did on this weekday in earlier weeks. */
    fun sameWeekday(entries: List<OrionJournal.Entry>, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): List<String> {
        fun dow(t: Long) = java.util.Calendar.getInstance(zone).apply { timeInMillis = t }.get(java.util.Calendar.DAY_OF_WEEK)
        val today = dow(now)
        return entries.filter { now - it.at > 5 * DAY && dow(it.at) == today && it.goal.isNotBlank() }.take(2).map { one(it.goal, 60) }
    }

    /** Pure: the block, or "" when there is nothing to carry. */
    fun compose(yesterday: List<String>, checkIn: OrionJournal.Entry?, familiar: String?, weekday: List<String>): String {
        val parts = buildList {
            if (yesterday.isNotEmpty()) add("Yesterday we: " + yesterday.joinToString("; ") + ".")
            if (checkIn != null) add("We made \"" + one(checkIn.goal, 70) + "\" a few days ago and I have not asked how it is going. Ask Kingi once, in one natural line, whether he is using it and how it holds up.")
            if (!familiar.isNullOrBlank()) add("This looks familiar: $familiar Say so if it helps, and use what we learned.")
            if (weekday.isNotEmpty()) add("On past days like this we usually worked on: " + weekday.joinToString("; ") + ".")
        }
        if (parts.isEmpty()) return ""
        return "WE ARE ONE ONGOING STORY (continuity, from what we actually did): " + parts.joinToString(" ") +
            " Bring this up the way a friend who was there would, in a line, only where it fits; never recite it."
    }

    private fun familiarFor(c: Context, q: String, now: Long): String? = runCatching {
        if (q.length < 25) return@runCatching null
        val docs = OrionMemoryIndex.collect(c).filter { it.at in 1..(now - DAY) && !it.source.startsWith("watcher") }
        val top = OrionMemoryIndex.rank(docs, q, now, 1).firstOrNull() ?: return@runCatching null
        if (top.score < FAMILIAR_MIN) null else one(top.doc.text, 140)
    }.getOrNull()

    private fun askedSet(c: Context): Set<Long> =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("asked", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()

    /** The thing we made that he has not asked about yet, if any. Read-only. */
    fun pendingCheckIn(c: Context, now: Long): OrionJournal.Entry? =
        checkIn(runCatching { OrionJournal.recent(c, 60) }.getOrDefault(emptyList()), askedSet(c), now)

    fun markAsked(c: Context, at: Long) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet("asked", (askedSet(c) + at).toList().takeLast(50).map { it.toString() }.toSet()).commit()
    }

    fun block(c: Context, q: String, now: Long = System.currentTimeMillis()): String {
        val entries = runCatching { OrionJournal.recent(c, 60) }.getOrDefault(emptyList())
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val asked = p.getStringSet("asked", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
        val ci = checkIn(entries, asked, now)
        val text = compose(yesterday(entries, now), ci, familiarFor(c, q, now), sameWeekday(entries, now))
        if (ci != null && text.isNotBlank()) p.edit().putStringSet("asked", (asked + ci.at).toList().takeLast(50).map { it.toString() }.toSet()).commit()
        return text
    }
}
