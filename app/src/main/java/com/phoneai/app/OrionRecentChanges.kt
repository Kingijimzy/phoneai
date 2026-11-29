package com.phoneai.app

import android.content.Context

/**
 * Orion's only honest window onto its own development history.
 *
 * Kingi asked Orion to report where a filter it coded last week ended up, and Orion had nothing
 * real to answer from — OrionCapabilityAwareness tracks installed tools and extensions, and
 * OrionEvolution tracks forged-tool health, but neither one knows what actually changed in
 * Orion's own source. Without this, any answer to "what did you build" is either silence or a
 * plausible-sounding guess stitched from conversation memory, which is exactly the kind of
 * unverified claim this project keeps pushing back on.
 *
 * `orion_recent_changes.txt` is generated fresh for every build straight from `git log` (see
 * `generateRecentChanges` in app/build.gradle.kts), so what ships is always the real commit
 * history of the exact build running on the phone — never a hand-maintained changelog that goes
 * stale the moment the next commit lands.
 */
internal object OrionRecentChanges {
    @Volatile private var cached: String? = null

    fun summary(context: Context): String = format(cached ?: load(context).also { cached = it })

    /** Pure formatting, split out from the asset read so it can be tested without a real asset file. */
    internal fun format(log: String): String {
        if (log.isBlank() || log.startsWith("unavailable:")) return ""
        val lines = log.lineSequence().filter { it.isNotBlank() }.take(25).toList()
        if (lines.isEmpty()) return ""
        return "RECENT SOURCE CHANGES (this build's own real git history, newest first — ground truth for " +
            "\"what did you build/change/fix\", not a guess):\n" + lines.joinToString("\n") { "- $it" }
    }

    private fun load(context: Context): String = try {
        context.applicationContext.assets.open("orion_recent_changes.txt").bufferedReader().use { it.readText() }
    } catch (e: Exception) { "" }
}
