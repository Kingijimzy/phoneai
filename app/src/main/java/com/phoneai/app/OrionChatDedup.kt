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
        if (common * 10 >= shorter * 8) return true
        return shorter >= 60 && tokenSimilar(a, b)
    }

    /**
     * True when [next] may take the place of the already shown [shown]: it is not clearly shorter. A shorter text that is just
     * the opening of [shown], or a much shorter different text, would make part of the answer the owner read vanish.
     */
    fun mayReplace(shown: String, next: String): Boolean {
        val a = norm(shown); val b = norm(next)
        if (b.isEmpty()) return false
        if (b.length >= a.length * 0.9) return true
        if (a.length < 200) return true
        return !(a.startsWith(b) || b.length < a.length * 0.5)
    }

    private fun tokens(s: String): Set<String> =
        s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter { it.isNotEmpty() }.toSet()

    /** Same words with different markdown, backticks or punctuation (a streamed draft vs its final form). */
    fun tokenSimilar(a: String, b: String): Boolean {
        val x = tokens(a); val y = tokens(b)
        if (x.size < 6 || y.size < 6) return false
        val inter = x.count { it in y }
        return inter.toDouble() / (x.size + y.size - inter) >= 0.85
    }

    /**
     * Cleans one reply for display: the model's own "[THOUGHT]" scratch lines never show as content, and a
     * paragraph repeated back to back (a streamed draft printed again with the final) shows once.
     * Fenced code is left untouched.
     */
    fun tidy(text: String): String {
        if (text.isBlank() || text.contains("```")) return text
        val noThought = if (text.contains("[THOUGHT]")) text.lines().filterNot { it.trimStart().startsWith("[THOUGHT]") }.joinToString("\n") else text
        val paragraphs = noThought.split(Regex("\\n\\s*\\n"))
        if (paragraphs.size < 2) return noThought.trim().ifEmpty { noThought }
        val out = ArrayList<String>(paragraphs.size)
        for (p in paragraphs) {
            if (p.isBlank()) continue
            val at = out.indexOfFirst { norm(it).length > 12 && sameAnswer(it, p) }
            if (at >= 0) {
                if (p.length > out[at].length) out[at] = p
            } else out += p
        }
        return out.joinToString("\n\n").trim()
    }
}
