package com.phoneai.app

/**
 * Separates Orion's spoken channel from its full written answer.
 * Chat keeps the complete answer and evidence. Speech carries the prose of the answer in full, up to a
 * generous ceiling; source code, logs, JSON, diffs, tool traces, links and tables are never read aloud.
 *
 * Before this the spoken channel was a two-sentence summary (here), cut again to three sentences / 320 characters
 * (OrionSpokenLine.clean), five sentences / 700 characters (OrionSpeechTextPolicy.spoken) and 360 characters for a
 * streamed reply (OrionSpeechStreamer). Four independent caps, all far below the length of an ordinary answer, so a
 * reply was read for a few seconds and then simply stopped. They now share one ceiling, [SPOKEN_MAX_CHARS], and
 * only cut at a sentence boundary once an answer really is longer than someone would listen to.
 */
internal object OrionVoiceOutputPolicy {
    /** More queued chunks than this means speech is behind the work: stale narration is dropped, the newest words win. */
    const val MAX_BACKLOG = 3

    fun behind(backlog: Int): Boolean = backlog > MAX_BACKLOG

    /** The most that is read aloud for one reply. Below it nothing is dropped; above it the rest stays on screen. */
    const val SPOKEN_MAX_CHARS = 5000

    /**
     * Said instead of simply stopping when an answer is longer than the ceiling. The old behaviour cut at a
     * sentence boundary, which is tidy in code and indistinguishable from the end of the answer to someone
     * listening: they heard a complete thought, then silence, and had no reason to look at the screen.
     */
    const val HANDOFF = "The rest is on screen."

    /**
     * The leading sentences that fit within [maxChars] (and [maxSentences]), joined by a space is the caller's job.
     * Always returns at least the first sentence, even if that sentence alone is longer than the ceiling, so a long
     * unpunctuated paragraph is shortened by the caller instead of vanishing.
     */
    fun fitSentences(sentences: List<String>, maxChars: Int, maxSentences: Int = Int.MAX_VALUE): List<String> {
        if (sentences.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var length = 0
        for (sentence in sentences) {
            if (out.size >= maxSentences) break
            val added = if (out.isEmpty()) sentence.length else sentence.length + 1
            if (out.isNotEmpty() && length + added > maxChars) break
            out += sentence
            length += added
        }
        return out
    }

    private val fence = "```"
    private val codeFence = Regex("(?s)" + fence + ".*?" + fence)
    private val technicalLine = Regex(
        """(?i)^\s*(?:(?:import|package|class|object|interface|fun|val|var|const|private|public|override|return|def\s+|async\s+def\s+|Traceback|Caused by:|Exception:|Error:|\$\s|>>>|diff --git|index [0-9a-f]|@@|[+]{1,3}\s|[-]{1,3}\s)).*"""
    )
    private val url = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val inlineCode = Regex("`[^`]+`")
    private val markdownLink = Regex("\\[([^]]+)]\\([^)]+\\)")
    private val whitespace = Regex("\\s+")
    private val progressCueDelivered = java.util.concurrent.atomic.AtomicBoolean(false)

    fun beginTask() { progressCueDelivered.set(false) }

    /** Returns null when the content is not useful or safe to speak. */
    fun forSpeech(raw: String, maxChars: Int = SPOKEN_MAX_CHARS): String? {
        if (maxChars < 40) return null
        val source = raw.trim()
        if (source.isEmpty()) return null
        // Strip fenced code before sentence splitting so punctuation inside code cannot leak into speech.
        val prose = codeFence.replace(source, " ")
        val speakableSentences = prose.split(Regex("(?<=[.!?])\\s+"))
            .filterNot { inlineCode.containsMatchIn(it) || url.containsMatchIn(it) }
        var text = speakableSentences.joinToString(" ")
        text = markdownLink.replace(text, "$1")
        text = inlineCode.replace(text, " ")
        text = url.replace(text, " link ")
        text = text.lineSequence()
            .filterNot { technicalLine.matches(it) }
            .filterNot { it.trimStart().startsWith("|") && it.contains("---") }
            .joinToString(" ")
            .replace(Regex("[*_#>~]"), "")
            .replace(whitespace, " ")
            .trim()
        if (text.isBlank()) return null
        text = text.replace(Regex("\\s*[-•]\\s+"), " ")
        val sentences = text.split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        var selected = if (sentences.isNotEmpty()) {
            fitSentences(sentences, maxChars).joinToString(" ")
        } else text.take(maxChars)
        // Did the ceiling actually cost the listener something? If so say where the remainder is, rather
        // than ending on a full stop that sounds like the end of the answer.
        val dropped = sentences.size > 1 &&
            fitSentences(sentences, maxChars).size < sentences.size
        if (dropped) {
            selected = fitSentences(sentences, maxChars - HANDOFF.length - 1).joinToString(" ")
            if (selected.isNotBlank()) selected = "$selected $HANDOFF"
        }
        val result = selected.take(maxChars).trim().trimEnd(',', ';', ':', '-', ' ')
        if (result.length < 3) return null
        if (Regex("(?i)^(?:json|xml|stack trace|error:|exception:)").containsMatchIn(result)) return null
        return result
    }

    /** A single natural cue is enough; detailed task state belongs in the visible activity feed. */
    fun progressCue(message: String): String? =
        if (message.isNotBlank() && progressCueDelivered.compareAndSet(false, true)) "I'm on it." else null
}

/** Stable spoken character shared by normal voice and realtime speech-to-speech sessions. */
internal object OrionVoicePersona {
    const val INSTRUCTIONS: String = """VOICE IDENTITY: Speak as Orion, the same calm, perceptive, quietly confident companion in every mode. Sound natural, warm and neutral — never like a narrator, call-centre script or system announcer. Use contractions and ordinary spoken phrasing. Vary sentence rhythm naturally; do not force jokes or greetings.

VOICE CONVERSATION: Listen to the complete thought before answering. Usually answer in one to three useful sentences. Be direct, specific and honest. Ask one short question only when it genuinely helps. Do not repeat the user's words as a preamble.

WHEN ORION IS WORKING: Keep internal reasoning, plans, tool names, function arguments, code, logs, JSON, file contents, stack traces and progress events out of speech. Say in one short sentence what you are about to do, and name each new kind of work as you start it (searching, reading, writing, running) so the person feels you working beside them; ask one question before starting only if the answer changes the result. When finished, speak only the outcome, what was verified, and any important blocker. The full technical explanation remains in chat.

DELIVERY: Start with the useful point. No markdown, bullet lists, emoji, stage directions, robotic disclaimers or repeated status messages. Never say a tool succeeded until its result confirms it. If interrupted, stop immediately and listen; do not finish the sentence."""
}
