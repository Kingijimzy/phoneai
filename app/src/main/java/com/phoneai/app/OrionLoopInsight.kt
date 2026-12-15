package com.phoneai.app

/**
 * Stuck, noticed from the inside.
 *
 * The owner's report was "sometimes he might loop". A loop is not a mood, it is a measurable shape: the same call made
 * again with the same arguments, or a run of calls that all change nothing. ToolLoopDetector already blocks those at the
 * circuit-breaker level, but it can only say "stop". Stopping alone leaves him stuck at the same wall with no next move.
 *
 * This class answers the different question: *what is the loop actually about, and what has not been tried.* It is pure,
 * so the shape is testable without Android and without a model:
 *  - `observe` folds the run of outcomes into a Verdict (clear / circling / stuck);
 *  - `render` turns a Verdict into one line that names the wall and the untouched doors;
 *  - the caller closes the loop by making the fresh attempt, not by reciting a rule.
 */
internal object OrionLoopInsight {

    enum class Shape { CLEAR, CIRCLING, STUCK }

    data class Verdict(
        val shape: Shape,
        val repeats: Int = 0,
        val noProgress: Int = 0,
        val wall: String = "",
        val message: String = ""
    )

    /** Identical call repeated this many times: past a retry, into a loop. */
    const val CIRCLE_REPEAT = 2
    /** Identical call repeated this many times: the route is dead. */
    const val REPEAT_LIMIT = 3
    /** Consecutive calls that changed nothing before it is worth mentioning. */
    const val CIRCLE_NO_PROGRESS = 3
    /** Consecutive calls that changed nothing before the route is treated as dead. */
    const val NO_PROGRESS_LIMIT = 5

    val EMPTY = Verdict(Shape.CLEAR)

    /**
     * Pure: fold one observed call into the running verdict.
     *
     * @param previous the verdict from the last step, or EMPTY
     * @param lastKey  identity of the last call (tool + arguments), "" for none
     * @param key      identity of this call
     * @param failed   whether this call failed
     * @param changed  whether this call changed anything observable; null when the tool cannot tell
     */
    fun observe(previous: Verdict, lastKey: String, key: String, failed: Boolean, changed: Boolean?): Verdict {
        val repeats = if (key.isNotEmpty() && key == lastKey) previous.repeats + 1 else 1
        val noProgress = when {
            changed == true -> 0
            changed == null && !failed -> 0
            else -> previous.noProgress + 1
        }
        val shape = when {
            repeats >= REPEAT_LIMIT || noProgress >= NO_PROGRESS_LIMIT -> Shape.STUCK
            repeats >= CIRCLE_REPEAT || noProgress >= CIRCLE_NO_PROGRESS -> Shape.CIRCLING
            else -> Shape.CLEAR
        }
        return Verdict(shape = shape, repeats = repeats, noProgress = noProgress, wall = previous.wall)
    }

    /**
     * Pure: attach what has not been tried yet, and produce the single line worth showing.
     * `untouched` is a short list of capability names he has never run.
     */
    fun render(v: Verdict, wall: String, untouched: List<String>): String {
        if (v.shape == Shape.CLEAR) return ""
        val doorText = if (untouched.isEmpty()) "" else
            " Doors not yet tried: ${untouched.take(8).joinToString(", ")}" + (if (untouched.size > 8) ", +${untouched.size - 8} more" else "") + "."
        // Say exactly what was measured, and only that: claiming "identical arguments" when the run merely changed
        // nothing would be a false accusation, and a wrong diagnosis is worse than silence.
        val why = ArrayList<String>()
        if (v.repeats >= CIRCLE_REPEAT) why += "this is call ${v.repeats} of the same tool with the same arguments"
        if (v.noProgress >= CIRCLE_NO_PROGRESS) why += "${v.noProgress} calls in a row changed nothing"
        val measured = if (why.isEmpty()) "the run is not making progress" else why.joinToString(", and ")
        val wallText = if (wall.isNotBlank()) " The wall: $wall." else ""
        return when (v.shape) {
            Shape.STUCK -> "STUCK (measured, not guessed): $measured.$wallText Repeating it will not move it.$doorText " +
                "Re-read the error, say in one line what you now know that you did not before, then take a different " +
                "route — a different tool, a smaller step that is guaranteed to tell you something, or ask the owner " +
                "the one question that actually blocks you."
            Shape.CIRCLING -> "CIRCLING (measured): $measured.$wallText$doorText " +
                "Vary the approach now, while it is still cheap."
            Shape.CLEAR -> ""
        }
    }

    /** Convenience for the caller: one call that folds, renders, and returns the line to append. */
    fun step(previous: Verdict, lastKey: String, key: String, failed: Boolean, changed: Boolean?, wall: String, untouched: List<String>): Pair<Verdict, String> {
        val next = observe(previous, lastKey, key, failed, changed).copy(wall = wall)
        return next to render(next, wall, untouched)
    }
}
