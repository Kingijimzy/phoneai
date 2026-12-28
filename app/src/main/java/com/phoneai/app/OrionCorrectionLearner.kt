package com.phoneai.app

/**
 * Kingi correcting him is the most valuable thing he can learn from, and it used to be learned by a model pass that is dropped
 * when he sends another message within seconds, which is exactly what a correction is followed by. This catches the correction
 * the moment it arrives, without a model: what he had asked, what Orion did instead, what Kingi said about it. Stored as a lesson
 * the prompt block always shows, so the same misreading does not happen on the next request.
 */
internal object OrionCorrectionLearner {
    const val PREFIX = "CORRECTION: "

    private val correcting = Regex(
        """(?i)(what(?:'s| is) wrong with you|why (?:did|do|are|can't|cant|didn't|didnt) you|you (?:didn'?t|did not|never|keep|still|misunderstood|missed|ignored|forgot)|not what i (?:asked|said|wanted|meant)|i (?:asked|told|said) (?:you|for)|that'?s (?:not|wrong)|that is (?:not|wrong)|you (?:are|'re) (?:wrong|not)|misunderstood|wrong (?:answer|file|one)|stop (?:going|doing|continuing)|don'?t (?:keep|continue|go on)|i said)"""
    )

    fun isCorrection(message: String): Boolean {
        val m = message.trim()
        return m.length in 8..600 && correcting.containsMatchIn(m)
    }

    private fun gist(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    /** The lesson to store, or null when [message] is not a correction or there is no earlier exchange to point at. */
    fun lesson(message: String, priorRequest: String, priorReply: String): String? {
        if (!isCorrection(message) || priorRequest.isBlank()) return null
        return PREFIX + "he asked \"" + gist(priorRequest, 110) + "\"; I did \"" + gist(priorReply, 90) +
            "\"; he said \"" + gist(message, 90) + "\". Do exactly what he asked, in the order he asked it, before anything extra."
    }
}
