package com.phoneai.app

/**
 * Flaw detection with teeth: watches every tool result, tells Orion to change approach on repeats, and notices
 * when a failure was fixed so the lesson can be kept. Pure and per-conversation, so it is tested.
 */
internal class OrionFlawDetector {
    data class Observation(val hint: String? = null, val lesson: String? = null, val failed: Boolean = false, val repeated: Boolean = false)

    private var streak = 0
    private val seen = HashMap<String, Int>()
    private val lastFailure = HashMap<String, String>()

    fun reset() { streak = 0; seen.clear(); lastFailure.clear() }

    fun observe(tool: String, result: String): Observation {
        val text = result.trim()
        if (!isFailure(text)) {
            streak = 0
            val before = lastFailure.remove(tool) ?: return Observation()
            return Observation(lesson = "$tool failed (\"$before\") and then worked after a changed approach.")
        }
        streak++
        val line = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(110)
        val sig = tool + "|" + line.lowercase().replace(Regex("\\d+"), "#").take(60)
        val n = (seen[sig] ?: 0) + 1
        seen[sig] = n
        lastFailure[tool] = line
        val hint = when {
            n >= 2 || streak >= 3 ->
                "[SELF-CORRECT] This is ${if (n >= 2) "the same failure again" else "failure number $streak in a row"}. Do not repeat it. " +
                    "Take a different route (another tool, a smaller step, read the error properly first); if you are truly blocked, tell Kingi plainly what blocks you and what you already tried."
            else ->
                "[SELF-CORRECT] That failed: \"$line\". Work out why (wrong target, stale screen, missing permission, bad input), fix it in this same turn and check the result, instead of reporting it as done or giving up."
        }
        return Observation(hint = hint, failed = true, repeated = n >= 2 || streak >= 3)
    }

    companion object {
        fun isFailure(text: String): Boolean {
            val t = text.trimStart().lowercase()
            return t.startsWith("error") || t.startsWith("failed") || t.contains("traceback (most recent call last)") ||
                t.contains("verify fail") || t.contains("not verified:")
        }
    }
}
