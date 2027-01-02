package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The shape of a big job, kept on disk and shown to him every turn so a long build cannot slip out of his context:
 * the stage list, the file map, what was reused from where, and which stages are really checked. Written once at the start (skeleton first),
 * ticked off one stage at a time with the check that proved it. Reuse is recorded by name, so nothing reused is ever called "from scratch".
 */
internal object OrionProjectSpine {
    data class Stage(val name: String, val done: Boolean, val check: String)
    data class Spine(val title: String, val stages: List<Stage>, val files: List<String>, val reused: List<String>, val notes: List<String>, val at: Long, val folder: String = "")

    private const val PREFS = "orion_spine"
    private const val STALE_MS = 3L * 24 * 3_600_000L
    private const val MAX_STAGES = 12

    /** Pure: one stage per line or array entry, leading bullets and numbering stripped. */
    fun lines(raw: String): List<String> = raw.split('\n').map { it.trim().trimStart('-', '*', '•').replace(Regex("^\\d+[.)]\\s*"), "").trim() }.filter { it.isNotBlank() }

    fun create(title: String, stages: List<String>, files: List<String>, reused: List<String>, now: Long): Spine =
        Spine(title.trim().take(80), stages.map { it.take(100) }.distinct().take(MAX_STAGES).map { Stage(it, false, "") }, files.map { it.take(100) }.take(30), reused.map { it.take(100) }.take(10), emptyList(), now)

    /** Pure: mark the stage whose name matches (exact, then by containment). A stage is only done with a stated check. */
    fun finish(s: Spine, name: String, check: String, now: Long): Pair<Spine, String> {
        if (check.isBlank()) return s to "a stage is done only with the check that proved it: say what you ran or looked at"
        val n = name.trim().lowercase()
        val i = s.stages.indexOfFirst { it.name.lowercase() == n }.takeIf { it >= 0 } ?: s.stages.indexOfFirst { n.isNotBlank() && (it.name.lowercase().contains(n) || n.contains(it.name.lowercase())) }
        if (i < 0) return s to "no stage called that; the stages are: " + s.stages.joinToString("; ") { it.name }
        val st = s.stages.toMutableList(); st[i] = st[i].copy(done = true, check = check.trim().take(120))
        val left = st.count { !it.done }
        return s.copy(stages = st, at = now) to if (left == 0) "all stages done and checked" else "stage done; next: " + st.first { !it.done }.name
    }

    fun note(s: Spine, text: String, now: Long) = s.copy(notes = (s.notes + text.trim().take(120)).takeLast(6), at = now)

    /** Pure: the block he sees each turn. Short, with the next stage named and the reuse rule stated. */
    fun render(s: Spine): String {
        val done = s.stages.count { it.done }
        val next = s.stages.firstOrNull { !it.done }
        val list = s.stages.joinToString("; ") { (if (it.done) "[x] " else if (it === next) "[next] " else "[ ] ") + it.name }
        return buildString {
            append("PROJECT SPINE \"${s.title}\" ($done of ${s.stages.size} stages checked): $list.")
            if (s.files.isNotEmpty()) append(" Files: " + s.files.take(8).joinToString(", ") + ".")
            if (s.reused.isNotEmpty()) append(" Reused (say so, never call it from scratch): " + s.reused.joinToString("; ") + ".")
            if (s.notes.isNotEmpty()) append(" Decisions: " + s.notes.takeLast(3).joinToString("; ") + ".")
            append(if (next != null) " Do the [next] stage now, fully, then check it and mark it with belief op=spine_done." else " All stages are checked: report and stop.")
        }.take(1200)
    }

    private fun toJson(s: Spine) = JSONObject().put("title", s.title).put("at", s.at)
        .put("stages", JSONArray(s.stages.map { JSONObject().put("n", it.name).put("d", it.done).put("c", it.check) }))
        .put("folder", s.folder).put("files", JSONArray(s.files)).put("reused", JSONArray(s.reused)).put("notes", JSONArray(s.notes))

    private fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

    private fun fromJson(j: JSONObject): Spine {
        val st = j.optJSONArray("stages")
        return Spine(j.optString("title"), if (st == null) emptyList() else (0 until st.length()).map { val o = st.getJSONObject(it); Stage(o.optString("n"), o.optBoolean("d"), o.optString("c")) },
            strings(j.optJSONArray("files")), strings(j.optJSONArray("reused")), strings(j.optJSONArray("notes")), j.optLong("at"), j.optString("folder"))
    }

    fun load(c: Context): Spine? = runCatching { fromJson(JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("spine", "") ?: "")) }.getOrNull()?.takeIf { it.stages.isNotEmpty() }
    private fun save(c: Context, s: Spine) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("spine", toJson(s).toString()).commit() }

    /** Pure: share of stages checked, 0..1. */
    fun progress(s: Spine): Float = if (s.stages.isEmpty()) 0f else s.stages.count { it.done }.toFloat() / s.stages.size

    /** Pure: the workspace folder this project lives in, found by a shared word of four letters or more. */
    fun matchDir(title: String, dirNames: List<String>, folder: String = ""): String? {
        if (folder.isNotBlank()) dirNames.firstOrNull { it.equals(folder, ignoreCase = true) }?.let { return it }
        val words = title.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 4 }.toSet()
        return dirNames.firstOrNull { d -> val n = d.lowercase(); n in title.lowercase() || words.any { it in n } }
    }

    /** The current project first, then the last few earlier ones, so "where are we" survives changing the model or closing the app. */
    fun all(c: Context): List<Spine> {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hist = runCatching { JSONArray(p.getString("history", "[]")) }.getOrDefault(JSONArray())
        return listOfNotNull(load(c)) + (0 until hist.length()).mapNotNull { runCatching { fromJson(hist.getJSONObject(it)) }.getOrNull() }
    }

    private fun archive(c: Context, old: Spine) {
        if (old.stages.isEmpty()) return
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hist = runCatching { JSONArray(p.getString("history", "[]")) }.getOrDefault(JSONArray())
        val keep = JSONArray(); (maxOf(0, hist.length() - 4) until hist.length()).forEach { keep.put(hist.get(it)) }
        keep.put(toJson(old))
        p.edit().putString("history", keep.toString()).commit()
    }

    private const val SHOW_OPEN_MS = 7L * 24 * 3_600_000L
    private const val SHOW_DONE_MS = 6L * 3_600_000L
    private const val BUILD_STEPS = 5
    private const val LONG_STEPS = 12
    private val BUILD_TOOL = Regex("(?i)write|patch|edit|build|compile|create_file|dev_python")

    fun key(s: Spine): String = s.title + "|" + s.stages.joinToString(",") { it.name }

    /** Pure: whether the chat shows the bar. An open project stays a week, a finished one a few hours, a dismissed one until its plan changes. */
    fun visible(s: Spine, now: Long, hidden: String): Boolean =
        s.stages.isNotEmpty() && hidden != key(s) && now - s.at <= if (s.stages.all { it.done }) SHOW_DONE_MS else SHOW_OPEN_MS

    fun forChat(c: Context, now: Long = System.currentTimeMillis()): Spine? =
        load(c)?.takeIf { visible(it, now, c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("hidden", "").orEmpty()) }

    fun hide(c: Context, s: Spine) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("hidden", key(s)).apply() }

    /** Pure: he is building something with several files and has written no plan, so there is nothing for Kingi to follow. */
    fun missingPlanNudge(steps: List<OrionRunLog.Step>, hasPlan: Boolean): String? =
        if (hasPlan || (steps.count { BUILD_TOOL.containsMatchIn(it.tool) } < BUILD_STEPS && steps.size < LONG_STEPS)) null
        else "[plan] This is a long job and Kingi cannot see where it stands. Write it now with belief op=spine (title, folder, stages one per line), " +
            "the first unfinished stage being the real core working on the phone, then tick each finished stage with op=spine_done and its check."

    fun promptBlock(c: Context, now: Long = System.currentTimeMillis()): String {
        val s = load(c) ?: return ""
        return if (now - s.at > STALE_MS || s.stages.all { it.done }) "" else render(s)
    }

    /** The tool surface: op spine (title, stages, files, reused), spine_done (text = stage, reason = the check), spine_note (text), spine_show. */
    fun run(c: Context, op: String, args: JSONObject, now: Long = System.currentTimeMillis()): String = when (op) {
        "spine" -> {
            val stages = args.optJSONArray("stages")?.let { strings(it) } ?: lines(args.optString("stages"))
            if (stages.size < 2) "a spine needs at least two stages, one per line"
            else {
                val s = create(args.optString("title", args.optString("text")), stages, args.optJSONArray("files")?.let { strings(it) } ?: lines(args.optString("files")),
                    args.optJSONArray("reused")?.let { strings(it) } ?: lines(args.optString("reused")), now).copy(folder = args.optString("folder").trim().trimEnd('/').substringAfterLast('/').take(80))
                load(c)?.takeIf { it.title != s.title }?.let { archive(c, it) }
                save(c, s); "spine written: ${s.stages.size} stages. First: ${s.stages.first().name}"
            }
        }
        "spine_done" -> load(c)?.let { s -> finish(s, args.optString("text"), args.optString("reason", args.optString("check")), now).also { save(c, it.first) }.second } ?: "no spine yet; write one with op=spine"
        "spine_note" -> load(c)?.let { s -> save(c, note(s, args.optString("text"), now)); "decision recorded" } ?: "no spine yet; write one with op=spine"
        else -> load(c)?.let { render(it) } ?: "no spine yet"
    }
}
