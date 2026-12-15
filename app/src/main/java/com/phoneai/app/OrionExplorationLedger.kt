package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * What he has, and what he has never touched.
 *
 * Orion knew his tools by name but not which of them he had ever actually used, so the surface he explored stayed the
 * surface he had explored before. This keeps a count per capability and turns it into one short line: how much of
 * himself is unvisited. The line is evidence and an invitation, never an instruction — no rule forces a call.
 *
 * Its real job is to stop the loop the owner described. A model that cannot see that it has been going in circles, and
 * cannot see the untouched options sitting next to it, repeats what it already tried. Showing both at once makes
 * repetition a choice rather than a blind spot.
 */
internal object OrionExplorationLedger {
    private const val PREFS = "orion_exploration_v1"
    private const val KEY = "counts"
    private const val MAX_TRACKED = 200

    @Volatile private var counts: MutableMap<String, Int>? = null
    @Volatile private var dirty = false

    /** Drop the in-memory copy so the next read reloads from disk, exactly as a fresh process would. */
    internal fun clearForTest() { counts = null; dirty = false }

    private fun map(c: Context): MutableMap<String, Int> {
        counts?.let { return it }
        return synchronized(this) {
            counts ?: load(c).also { counts = it }
        }
    }

    private fun load(c: Context): MutableMap<String, Int> {
        val out = HashMap<String, Int>()
        runCatching {
            val raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return@runCatching
            val o = JSONObject(raw)
            for (k in o.keys()) out[k] = o.optInt(k, 0)
        }
        return out
    }

    /** Record one use. Never throws: bookkeeping must not break a tool call. */
    fun note(c: Context, tool: String) {
        if (tool.isBlank()) return
        runCatching {
            val m = map(c)
            synchronized(m) { m[tool] = (m[tool] ?: 0) + 1 }
            dirty = true
        }
    }

    fun count(c: Context, tool: String): Int = runCatching { map(c)[tool] ?: 0 }.getOrDefault(0)

    /** Persist the current counts when anything changed. Cheap to call: an unchanged ledger writes nothing. */
    fun flush(c: Context) {
        if (!dirty) return
        runCatching {
            val m = HashMap(map(c))
            val trimmed = if (m.size > MAX_TRACKED) {
                m.entries.sortedByDescending { it.value }.take(MAX_TRACKED).associate { it.key to it.value }
            } else m
            val o = JSONObject()
            trimmed.forEach { (k, v) -> o.put(k, v) }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
            dirty = false
        }
    }

    /** Pure: split the registry into used and never-used, given the counts he has. */
    fun split(all: List<String>, used: Map<String, Int>): Pair<List<String>, List<String>> {
        val touched = all.filter { (used[it] ?: 0) > 0 }
        val untouched = all.filter { (used[it] ?: 0) == 0 }
        return touched to untouched
    }

    /**
     * Pure: the line he reads. Short on purpose — a wall of numbers is another rule to obey. It names the size of the
     * unvisited surface and a few concrete doors, and leaves the decision alone.
     */
    fun render(all: List<String>, used: Map<String, Int>, sample: Int = 8): String {
        if (all.isEmpty()) return ""
        val (touched, untouched) = split(all, used)
        if (untouched.isEmpty()) return ""
        val pct = if (all.isEmpty()) 0 else touched.size * 100 / all.size
        val doors = untouched.sorted().take(sample).joinToString(", ")
        val more = if (untouched.size > sample) ", +${untouched.size - sample} more" else ""
        return "UNEXPLORED (your own record of what you have run): $pct% of ${all.size} capabilities used at least once; " +
            "${untouched.size} never run. Never touched: $doors$more. " +
            "Nothing requires you to try these. If the direct route is stuck or you are repeating yourself, one of these " +
            "is a door you have not opened yet."
    }

    /** Pure convenience: the never-run capabilities, given what he has used. */
    fun untouchedOf(all: List<String>, used: Map<String, Int>): List<String> =
        all.filter { (used[it] ?: 0) == 0 }

    /** The never-run capabilities right now, sorted, for the stuck message. */
    fun untouched(c: Context): List<String> = runCatching {
        val all = ToolRegistry.all.filter { ToolRegistry.isImplemented(it.name) }.map { it.name }
        untouchedOf(all, map(c)).sorted()
    }.getOrDefault(emptyList())

    fun text(c: Context): String = runCatching {
        // Persist first: this is the once-per-turn point where the ledger is read, so it is also the natural place
        // to make the session's exploration survive a restart.
        flush(c)
        val all = ToolRegistry.all.filter { ToolRegistry.isImplemented(it.name) }.map { it.name }
        render(all, map(c))
    }.getOrDefault("")
}
