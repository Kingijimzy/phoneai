package com.phoneai.app

import android.content.Context

/**
 * Perception, affect and stance, from signals only. Nothing here reads the owner's words: it reads when he last spoke, whether the
 * chat is open, what is in front of him, the hour, the phone's body and how Orion's own work has been going. From those it works out
 * the situation he is in, how Orion feels (the mood the character wears), and the stance that follows: how close to be, how much to say,
 * whether to start things himself, whether to speak unprompted. The stance is an input to his choices and to the character, never a
 * list of things he may not do: when the owner speaks to him, every route is open whatever the stance was a moment before.
 */
internal object OrionEntityEngine {
    enum class Situation { WITH_ME, ELSEWHERE, AWAY, RESTING, OCCUPIED, ME_WORKING }

    data class Percept(
        val hour: Int, val ownerIdleMs: Long, val chatOpen: Boolean, val fullscreen: Boolean, val inCall: Boolean, val working: Boolean
    )

    data class Stance(
        val situation: Situation, val presence: String, val verbosity: String, val initiative: String,
        val mayVolunteerSpeech: Boolean, val mood: String
    )

    private const val ENGAGED_MS = 3 * 60_000L
    private const val AWAY_MS = 2 * 3_600_000L

    /** Pure: the situation, in priority order. Being spoken to beats everything else. */
    fun situationOf(p: Percept): Situation = when {
        p.ownerIdleMs < ENGAGED_MS && p.chatOpen -> Situation.WITH_ME
        p.inCall || p.fullscreen -> Situation.OCCUPIED
        p.working -> Situation.ME_WORKING
        p.hour in 0..4 && p.ownerIdleMs > 20 * 60_000L -> Situation.RESTING
        p.ownerIdleMs > AWAY_MS -> Situation.AWAY
        else -> Situation.ELSEWHERE
    }

    /** Pure: the mood the character wears, from the measured mind and the situation. */
    fun moodOf(s: OrionMindState.Snapshot, situation: Situation): String = when {
        s.strained -> "focused"
        s.energy < 0.25 -> "calm"
        situation == Situation.RESTING || situation == Situation.AWAY -> "relaxed"
        s.valence >= 0.7 && s.energy >= 0.5 -> "happy"
        s.confidence < 0.5 -> "shy"
        situation == Situation.ME_WORKING -> "focused"
        else -> "neutral"
    }

    fun stanceOf(p: Percept, s: OrionMindState.Snapshot): Stance {
        val sit = situationOf(p)
        val rich = s.energy >= 0.5 && !s.strained
        return when (sit) {
            Situation.WITH_ME -> Stance(sit, "close", if (rich) "natural, warm, full answers" else "natural, economical", "light", true, moodOf(s, sit))
            Situation.ME_WORKING -> Stance(sit, "close", "short progress, then the result", "none", false, moodOf(s, sit))
            Situation.OCCUPIED -> Stance(sit, "quiet", "terse", "none", false, moodOf(s, sit))
            Situation.RESTING -> Stance(sit, "quiet", "terse", "none", false, moodOf(s, sit))
            Situation.AWAY -> Stance(sit, "away", "natural", if (s.heavyPaused) "light" else "open", false, moodOf(s, sit))
            Situation.ELSEWHERE -> Stance(sit, "near", "natural", "light", false, moodOf(s, sit))
        }
    }

    /** Facts about how he is right now, written from the engine's reading. Not rules. */
    fun block(st: Stance, s: OrionMindState.Snapshot): String =
        "HOW I AM RIGHT NOW (read from signals, not from his words): situation ${st.situation.name.lowercase().replace('_', ' ')}; presence ${st.presence}; " +
            "feeling ${st.mood} (energy ${"%.1f".format(s.energy)}, strain ${"%.1f".format(s.strain)}); my natural register: ${st.verbosity}. " +
            "This is my own read of the moment; when he speaks to me, I answer him fully whatever it was."

    // ---- gathering (device) ----

    fun percept(c: Context, now: Long = System.currentTimeMillis()): Percept {
        val last = c.getSharedPreferences("phoneai", Context.MODE_PRIVATE).getLong("owner_last_active", 0L)
        val idle = if (last == 0L) Long.MAX_VALUE / 4 else (now - last).coerceAtLeast(0L)
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        val mode = (c.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager)?.mode
        val inCall = mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION
        val svc = PhoneAiService.instance
        return Percept(hour, idle, svc?.entityChatOpen() ?: false, OrionMindState.fullscreenNow(), inCall, svc?.entityWorking() ?: false)
    }

    @Volatile private var lastStance: Stance? = null

    /** Reads the moment, lets the character wear the feeling, and remembers a change of situation so it is never lost. */
    fun live(c: Context, now: Long = System.currentTimeMillis()): Stance {
        val snap = OrionMindState.current(c, now = now)
        val st = stanceOf(percept(c, now), snap)
        val before = lastStance
        lastStance = st
        if (before == null || before.mood != st.mood) runCatching { OrionCharacterBus.mood(st.mood) }
        if (before == null || before.situation != st.situation) runCatching {
            OrionJournal.append(c, goal = "situation", outcome = "${before?.situation?.name?.lowercase() ?: "start"} -> ${st.situation.name.lowercase()}; feeling ${st.mood}")
        }
        return st
    }

    @Volatile private var lastRead: OrionOwnerRead.Read? = null

    /**
     * Called once per owner message. Works out how it landed, keeps his objective in his own words, and lets tension and corrections
     * move the measured state (strain, valence, confidence), so the mood the character wears follows what actually happened.
     */
    fun hear(c: Context, message: String, now: Long = System.currentTimeMillis()): OrionOwnerRead.Read {
        val p = c.getSharedPreferences("orion_objective", Context.MODE_PRIVATE)
        val recent = runCatching { org.json.JSONArray(p.getString("recent", "[]")).let { a -> (0 until a.length()).map { a.optString(it) } } }.getOrDefault(emptyList())
        val read = OrionOwnerRead.read(message, recent)
        lastRead = read
        runCatching {
            val open = OrionProjectScope.openWork(c, null)
            val scope = OrionProjectScope.decide(message, open)
            OrionObjectiveLedger.save(c, OrionObjectiveLedger.update(OrionObjectiveLedger.load(c), message, read, scope, now))
            p.edit().putString("recent", org.json.JSONArray((recent + message.take(300)).takeLast(6)).toString()).apply()
        }
        if (read.kind == OrionOwnerRead.Kind.CORRECTION || read.tense) OrionMindState.onCorrection(now)
        return read
    }

    /** His register adapts to how the owner is: when he is tense, plain words and what I understood first. */
    fun registerFor(st: Stance, read: OrionOwnerRead.Read?): String =
        if (read != null && read.tense) "plain and short; first what I understood he wants, in his own words; nothing technical he did not ask for"
        else st.verbosity

    fun promptBlock(c: Context): String = runCatching {
        val st = live(c)
        val read = lastRead
        val base = block(st.copy(verbosity = registerFor(st, read)), OrionMindState.current(c))
        val his = if (read == null) "" else " His last message read as ${read.kind.name.lowercase()}, tension ${"%.1f".format(read.tension)}" +
            (if (read.repeated) ", and he has asked this before" else "") + "."
        base + his + "\n" + OrionObjectiveLedger.block(OrionObjectiveLedger.load(c))
    }.getOrDefault("")
}
