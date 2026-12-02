package com.phoneai.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File

/**
 * How Orion's previous processes actually ended. Android records this itself (crash, ANR, killed for memory...),
 * so a "closes by itself" report can be answered from evidence without anyone fetching a log. Abnormal endings
 * reach the brain through the watcher evidence.
 */
internal object OrionExitReasons {
    data class End(val label: String, val atMs: Long, val detail: String)

    // Values of android.app.ApplicationExitInfo.REASON_*; kept numeric so this stays unit-testable off-device.
    fun label(reason: Int): String? = when (reason) {
        2 -> "killed by a signal"
        3 -> "killed for low memory"
        4 -> "crashed (Java exception)"
        5 -> "crashed (native)"
        6 -> "stopped responding (ANR)"
        7 -> "failed to initialise"
        8 -> "restarted after a permission change"
        9 -> "killed for excessive resource use"
        12 -> "killed because a dependency died"
        14 -> "frozen and killed by the system"
        else -> null // normal exits, user swipes and force-stops are not faults
    }

    fun abnormal(ends: List<End>, now: Long, windowMs: Long = 48L * 3_600_000L): List<String> =
        ends.filter { now - it.atMs in 0..windowMs }.take(4).map {
            "ended ${OrionWatcherEvidence.ago(now - it.atMs)} ago: ${it.label}" + if (it.detail.isNotBlank()) " (${it.detail.take(120)})" else ""
        }

    /** First exception line and first app frame from the crash report the app itself saved. */
    fun crashHeadline(report: String): String {
        val lines = report.lines()
        val exception = lines.firstOrNull { Regex("^[\\w.$]+(Exception|Error)\\b").containsMatchIn(it.trim()) }?.trim().orEmpty()
        val frame = lines.firstOrNull { it.trim().startsWith("at com.phoneai") }?.trim().orEmpty()
        return listOf(exception, frame).filter { it.isNotBlank() }.joinToString(" ").take(240)
    }

    fun recent(c: Context): List<End> {
        val out = ArrayList<End>()
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.getHistoricalProcessExitReasons(c.packageName, 0, 6).forEach { e ->
                    label(e.reason)?.let { out += End(it, e.timestamp, e.description.orEmpty()) }
                }
            }
        }
        runCatching {
            val f = File(c.filesDir, "orion_last_crash.txt")
            if (f.isFile) {
                val head = crashHeadline(f.readText().take(24000))
                if (head.isNotBlank()) out += End("crashed (saved report)", f.lastModified(), head)
            }
        }
        return out.sortedByDescending { it.atMs }
    }
}
