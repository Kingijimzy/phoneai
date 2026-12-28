package com.phoneai.app

import android.content.Context

/**
 * One internal view of himself. Orion can read his own live state, watcher findings, capability map, routes,
 * repeated failures, delegation and how the app last ended without the owner opening any screen.
 */
internal object OrionLook {
    val parts = listOf("world", "watcher", "health", "capabilities", "routes", "failures", "team", "ends", "self")

    /** Pure: chooses which parts to render; unknown names fall back to a short menu instead of failing. */
    fun render(what: String, loaders: Map<String, () -> String>): String {
        val want = what.trim().lowercase().ifBlank { "all" }
        val keys = if (want == "all") loaders.keys.toList() else want.split(',', ' ').map { it.trim() }.filter { it in loaders }
        if (keys.isEmpty()) return "orion_look parts: " + loaders.keys.joinToString() + " (or all)."
        return keys.joinToString("\n\n") { k ->
            val text = runCatching { loaders.getValue(k)() }.getOrElse { "(${it.javaClass.simpleName} while reading $k)" }
            "## $k\n" + text.ifBlank { "(nothing recorded)" }.take(2500)
        }
    }

    fun view(c: Context, what: String): String {
        val app = c.applicationContext
        return render(what, linkedMapOf(
            "world" to { OrionWorldState.section(app) },
            "watcher" to { OrionWatcherEvidence.section(app) },
            "health" to { OrionToolHealth.section(app) },
            "capabilities" to { OrionCapabilityMap.summary() },
            "routes" to { OrionRouteMemory.summary(app) },
            "failures" to { OrionFailureMemory.section(app) },
            "team" to {
                "workers running ${OrionWorkers.runningCount()} of ${OrionWorkers.MAX_PARALLEL}; started this session ${OrionDelegation.sessionSpawned()}, agents asked ${OrionDelegation.sessionAsked()}\n" +
                    OrionWorkers.running().joinToString("\n") { "- ${it.id} ${it.label} (${it.steps} steps)" }
            },
            "ends" to { OrionExitReasons.abnormal(OrionExitReasons.recent(app), System.currentTimeMillis()).joinToString("\n").ifBlank { "no abnormal process ends in the last 48h" } },
            // The picture of the current task, readable by Orion himself rather than only injected
            // into his prompt. If he can inspect his own progress, he can reason about it on request.
            "self" to { OrionSelfView.render(app) }
        ))
    }
}
