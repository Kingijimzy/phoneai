package com.phoneai.app

/**
 * Thinking is never limited; the weak spot is investigating for an hour without changing anything. This watches the run's own steps and,
 * after a long read-only stretch, hands him a nudge to make the first change. It never blocks a tool, and it keeps confirmation: the
 * change is still checked afterwards.
 */
internal object OrionActionBias {
    private const val STREAK = 10
    private const val SHORT_STREAK = 6
    private const val MINUTES = 12L
    private val ACTION_TOOL = Regex("(?i)write|edit|patch|build|install|apply|commit|push|click|tap|type|spawn|create|compile|replace|move|delete")
    private val ACTION_SHELL = Regex("(?i)gradle|assemble|apksigner|zipalign|git (commit|push|apply)|\\bsed -i\\b|\\bcp |\\bmv |>>? ?[\\w/.~-]+|pip install|pm install|make\\b|adb install")

    fun isAction(s: OrionRunLog.Step): Boolean =
        ACTION_TOOL.containsMatchIn(s.tool) || ((s.tool.contains("shell") || s.tool.contains("python") || s.tool.contains("termux")) && ACTION_SHELL.containsMatchIn(s.title + " " + s.detail))

    /** Pure. Null when he is acting or has not investigated long enough. */
    fun nudge(steps: List<OrionRunLog.Step>, now: Long): String? {
        if (steps.isEmpty()) return null
        val lastAction = steps.indexOfLast { isAction(it) }
        val streak = steps.size - 1 - lastAction
        val since = if (lastAction >= 0) steps[lastAction].endedAt.takeIf { it > 0 } ?: steps[lastAction].startedAt else steps.first().startedAt
        val minutes = ((now - since) / 60_000L).coerceAtLeast(0)
        if (!(streak >= STREAK || (streak >= SHORT_STREAK && minutes >= MINUTES))) return null
        return "[action] $streak steps and about $minutes min of investigating with nothing changed yet. What you have found is enough to act on: " +
            "say in one line what you now know, then make the first change (patch, build or run it) before looking further. " +
            "Keep investigating only if one specific unknown blocks that very next change. Confirmation stays: check the change with a real result once it is made."
    }
}
