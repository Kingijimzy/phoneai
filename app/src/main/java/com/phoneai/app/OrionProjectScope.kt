package com.phoneai.app

import android.content.Context

/**
 * Decides, in code, whether a request is the project already in progress or a new one. Before this the answer was left to the
 * model reading the old project's notes, and with a large unfinished project in view it carried on with that one. Now the scope is
 * worked out from the owner's words and what is open, and a NEW scope removes the old project's notes from the prompt entirely.
 */
internal object OrionProjectScope {
    enum class Scope { NEW, CONTINUE, UNCLEAR, ANSWER, NONE }

    private val newMarker = Regex("""(?i)\b(?:build|create|make|write|design|develop|set ?up)\s+(?:me\s+|us\s+)?(?:a|an|new)\b""")
    private val ownedMarker = Regex("""(?i)\b(?:build|create|make|write|design|develop|set ?up|upgrade|finish|fix|improve|update)\s+(?:me\s+|us\s+)?(?:the|our|my|that|this|it)\b""")

    /** [open] is the text of everything unfinished: loops, the paused task, the journal's open intention. */
    fun decide(request: String, open: List<String>, tokens: (String) -> Set<String> = OrionMemoryIndex::tokens): Scope {
        val shift = OrionIntentShift.classify(request)
        if (shift == OrionIntentShift.Shift.ASKS_DONE) return Scope.ANSWER
        val openWork = open.filter { it.isNotBlank() }
        if (shift == OrionIntentShift.Shift.FRESH) return Scope.NEW
        if (shift == OrionIntentShift.Shift.RESUME) return Scope.CONTINUE
        if (openWork.isEmpty()) return if (shift == OrionIntentShift.Shift.NEW_JOB) Scope.NEW else Scope.NONE
        val mine = tokens(request)
        val overlap = openWork.maxOf { o -> tokens(o).intersect(mine).size }
        return when {
            newMarker.containsMatchIn(request) && overlap < 4 -> Scope.NEW
            ownedMarker.containsMatchIn(request) && overlap >= 1 -> Scope.CONTINUE
            overlap >= 2 -> Scope.CONTINUE
            shift == OrionIntentShift.Shift.NEW_JOB -> Scope.NEW
            else -> Scope.UNCLEAR
        }
    }

    /** The old project's notes are withheld when the scope is NEW or an answer-only question. */
    fun hidesOldProject(s: Scope): Boolean = s == Scope.NEW || s == Scope.ANSWER

    fun block(s: Scope, open: List<String>): String = when (s) {
        Scope.NEW -> "PROJECT SCOPE (decided by the app from his words): NEW project. Earlier project files and notes are not part of this; do not open, upgrade or copy them unless he names them."
        Scope.CONTINUE -> "PROJECT SCOPE (decided by the app from his words): CONTINUING earlier work: " + open.firstOrNull { it.isNotBlank() }.orEmpty().take(160) + ". Do not start over."
        Scope.UNCLEAR -> "PROJECT SCOPE (app could not tell): unfinished work exists (" + open.firstOrNull { it.isNotBlank() }.orEmpty().take(120) + "). Say your read in one line, then act on the likelier one without asking."
        else -> ""
    }

    fun openWork(c: Context, paused: String?): List<String> = buildList {
        paused?.let { add(it) }
        runCatching { OrionOpenLoops.pending(c).forEach { add(it.objective) } }
        runCatching { OrionJournal.openIntention(c).takeIf { it.isNotBlank() }?.let { add(it) } }
    }
}
