package com.phoneai.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Work Orion said it would do and has not finished.
 *
 * Two sources feed it: unfinished tasks from the existing TaskStore (so the task list stays the
 * user-facing truth) and promises made in conversation. A loop is what the background tick is
 * allowed to pick up on its own; [claim] records that it was taken so a second tick cannot start
 * the same objective twice.
 *
 * Status: open -> claimed -> done | failed.
 */
internal object OrionOpenLoops {
    private const val FILE = "orion_open_loops.json"
    private const val MAX_LOOPS = 40
    private const val CLAIM_COOLDOWN_MS = 6L * 60 * 60 * 1000
    private val lock = Any()

    data class Loop(
        val id: String,
        val objective: String,
        val source: String,
        val createdAt: Long,
        val dueAt: Long,
        val status: String,
        val claimedAt: Long
    )

    private fun file(c: Context) = File(c.filesDir, FILE)

    private fun read(c: Context): JSONArray = runCatching {
        JSONArray(AtomicFile(file(c)).openRead().bufferedReader().use { it.readText() })
    }.getOrDefault(JSONArray())

    private fun write(c: Context, array: JSONArray) {
        runCatching {
            val atomic = AtomicFile(file(c))
            val out = atomic.startWrite()
            try {
                out.write(array.toString().toByteArray())
                atomic.finishWrite(out)
            } catch (failure: Exception) {
                atomic.failWrite(out)
                throw failure
            }
        }
    }

    private fun load(c: Context): List<Loop> {
        val array = read(c)
        val out = mutableListOf<Loop>()
        for (index in 0 until array.length()) {
            val item = runCatching { array.getJSONObject(index) }.getOrNull() ?: continue
            out.add(
                Loop(
                    item.optString("id"),
                    item.optString("objective"),
                    item.optString("source"),
                    item.optLong("createdAt"),
                    item.optLong("dueAt"),
                    item.optString("status", "open"),
                    item.optLong("claimedAt")
                )
            )
        }
        return out
    }

    private fun save(c: Context, loops: List<Loop>) {
        val array = JSONArray()
        loops.take(MAX_LOOPS).forEach { loop ->
            array.put(
                JSONObject()
                    .put("id", loop.id)
                    .put("objective", loop.objective)
                    .put("source", loop.source)
                    .put("createdAt", loop.createdAt)
                    .put("dueAt", loop.dueAt)
                    .put("status", loop.status)
                    .put("claimedAt", loop.claimedAt)
            )
        }
        write(c, array)
    }

    private fun idFor(source: String, objective: String) = source + ":" + objective.take(80).lowercase().hashCode()

    fun add(c: Context, objective: String, source: String = "promise", dueAt: Long = 0L): Boolean {
        val text = objective.trim().take(400)
        if (text.length < 8) return false
        synchronized(lock) {
            val loops = load(c).toMutableList()
            val id = idFor(source, text)
            if (loops.any { it.id == id && it.status != "done" }) return false
            loops.add(0, Loop(id, text, source, System.currentTimeMillis(), dueAt, "open", 0L))
            save(c, loops)
            return true
        }
    }

    /**
     * Mirror unfinished tasks into the loop registry. A task that is still queued/open for more than
     * a day, or whose due time has passed, is work Orion owes Kingi. Completed tasks are not copied.
     */
    fun captureFromTasks(c: Context, now: Long = System.currentTimeMillis()) {
        val tasks = runCatching { TaskStore.all(c) }.getOrDefault(emptyList())
        synchronized(lock) {
            val loops = load(c).toMutableList()
            var changed = false
            tasks.forEach { task ->
                val unfinished = task.status in setOf("queued", "open", "in_progress", "running", "paused")
                if (!unfinished) return@forEach
                val due = task.dueAt
                val stale = due != null && due <= now || now - task.createdAt >= DAY_MS
                if (!stale) return@forEach
                val id = "task:" + task.id
                if (loops.any { it.id == id }) return@forEach
                val objective = task.title.ifBlank { task.details }
                if (objective.isBlank()) return@forEach
                loops.add(Loop(id, objective.take(400), "task", task.createdAt, due ?: 0L, "open", 0L))
                changed = true
            }
            if (changed) save(c, loops)
        }
    }

    fun due(c: Context, now: Long = System.currentTimeMillis()): List<Loop> {
        captureFromTasks(c, now)
        return load(c)
            .filter { loop ->
                loop.status == "open" &&
                    (loop.claimedAt == 0L || now - loop.claimedAt > CLAIM_COOLDOWN_MS) &&
                    (loop.dueAt == 0L || loop.dueAt <= now)
            }
            .sortedBy { if (it.dueAt == 0L) Long.MAX_VALUE else it.dueAt }
    }

    fun claim(c: Context, id: String): Boolean = synchronized(lock) {
        val loops = load(c)
        val target = loops.firstOrNull { it.id == id } ?: return@synchronized false
        save(c, loops.map { if (it.id == id) target.copy(status = "claimed", claimedAt = System.currentTimeMillis()) else it })
        true
    }

    fun complete(c: Context, id: String, failed: Boolean = false) = synchronized(lock) {
        val loops = load(c)
        save(c, loops.map { if (it.id == id) it.copy(status = if (failed) "failed" else "done") else it })
    }

    /** Closes the loop that [add] made for this source and objective, if it is still open. */
    fun closeFor(c: Context, source: String, objective: String) = complete(c, idFor(source, objective.trim().take(400)))

    fun pending(c: Context): List<Loop> = load(c).filter { it.status == "open" || it.status == "claimed" }

    private const val DAY_MS = 24L * 60 * 60 * 1000
}