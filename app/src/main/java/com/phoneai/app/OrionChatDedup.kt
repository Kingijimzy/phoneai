package com.phoneai.app

/**
 * Decides whether a finished assistant message is the same answer as the draft already on screen
 * (streamed text, then the final text with whitespace, tidying or an appended note changed), so it
 * replaces the draft in place instead of showing the answer twice.
 */
internal object OrionChatDedup {
    private fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim()

    fun sameAnswer(previous: String, next: String): Boolean {
        val a = norm(previous)
        val b = norm(next)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b || a.startsWith(b) || b.startsWith(a)) return true
        val shorter = minOf(a.length, b.length)
        if (shorter < 40) return false
        var common = 0
        while (common < shorter && a[common] == b[common]) common++
        return common * 10 >= shorter * 6
    }
}
