package com.phoneai.app

import android.content.Context

/**
 * What the soul watcher has actually seen, handed to the brain as evidence. The watcher used to write its findings
 * to files and Telegram only, so Orion never knew whether it was running, stale, or had found something. This also
 * says plainly when nothing is watching, so he doesn't assume a safety net that isn't there.
 */
internal object OrionWatcherEvidence {
    const val HEADER = "WATCHER (live evidence from the background watcher)"

    fun ago(ms: Long): String = when {
        ms < 90_000 -> "${ms / 1000}s"
        ms < 60 * 60_000 -> "${ms / 60_000}m"
        ms < 48 * 3_600_000L -> "${ms / 3_600_000}h"
        else -> "${ms / 86_400_000L}d"
    }

    /** Pure: compact facts, no instructions. */
    fun build(
        coreOn: Boolean, proactiveOn: Boolean, status: String, action: String, lastTickAt: Long, now: Long,
        pendingProposals: Int, degradedTools: List<String>, newTools: List<String>, missingTools: List<String>,
        repeatedFailures: List<String>, recentEnds: List<String> = emptyList()
    ): String {
        val lines = ArrayList<String>()
        val why = buildList {
            if (!coreOn) add("orion_core is off")
            if (!proactiveOn) add("the proactive pack is off")
        }
        when {
            why.isNotEmpty() -> lines += "state: NOT watching in the background (${why.joinToString(" and ")}); you only know what you check yourself this turn."
            lastTickAt <= 0L -> lines += "state: enabled but has not completed a tick yet."
            else -> lines += "state: last tick ${ago((now - lastTickAt).coerceAtLeast(0))} ago, readiness=${status.ifBlank { "unknown" }}, did=${action.ifBlank { "nothing" }}" +
                if (now - lastTickAt > 6 * 3_600_000L) " (stale: it should tick whenever the phone is in use)" else ""
        }
        if (degradedTools.isNotEmpty()) lines += "degraded tools: " + degradedTools.take(6).joinToString()
        if (newTools.isNotEmpty()) lines += "new since last scan: " + newTools.take(6).joinToString()
        if (missingTools.isNotEmpty()) lines += "gone since last scan: " + missingTools.take(6).joinToString()
        if (repeatedFailures.isNotEmpty()) lines += "failing repeatedly: " + repeatedFailures.take(4).joinToString("; ")
        if (recentEnds.isNotEmpty()) lines += "app process " + recentEnds.joinToString("; ")
        if (pendingProposals > 0) lines += "$pendingProposals learning proposal(s) waiting for the owner's review"
        return HEADER + "\n" + lines.joinToString("\n") { "- $it" }
    }

    fun section(c: Context): String {
        val app = c.applicationContext
        val snap = runCatching { SoulEngineState.snapshot(app) }.getOrNull()
        val aware = runCatching { OrionCapabilityAwareness.state(app) }.getOrNull()
        val repeated = runCatching { OrionFailureMemory.repeated(app).map { "${it.tool} x${it.count}" } }.getOrDefault(emptyList())
        return build(
            coreOn = runCatching { AgentPolicy.backgroundEnabled(app, "orion_core") }.getOrDefault(false),
            proactiveOn = runCatching { AgentPolicy.backgroundEnabled(app, "proactive") }.getOrDefault(false),
            status = snap?.watcherStatus.orEmpty(), action = snap?.watcherAction.orEmpty(),
            lastTickAt = snap?.watcherAt ?: 0L, now = System.currentTimeMillis(),
            pendingProposals = snap?.proposals?.count { it.status == SoulEngineState.ProposalStatus.PENDING } ?: 0,
            degradedTools = aware?.failing.orEmpty(), newTools = aware?.added.orEmpty(), missingTools = aware?.removed.orEmpty(),
            repeatedFailures = repeated,
            recentEnds = runCatching { OrionExitReasons.abnormal(OrionExitReasons.recent(app), System.currentTimeMillis()) }.getOrDefault(emptyList())
        )
    }
}
