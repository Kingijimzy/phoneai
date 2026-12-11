package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns verified, clean runs into replayable skills. When the same kind of request succeeds twice with the same
 * sequence of safe tools, the sequence is saved as a macro, and the next similar request is told to run it first.
 * The model is then only needed when a step breaks. Never learns from runs that had a failure, and never saves
 * steps that message people, spend money, touch secrets or change Orion's own memory.
 */
internal object OrionSkillLearner {
    data class Step(val tool: String, val args: JSONObject)

    private val avoid = Regex("(?i)(send|sms|call|dial|pay|delete|wipe|post|publish|vault|trade|order|email|gmail|telegram|message|transfer|purchase|uninstall|reset|whatsapp|remember|journal|recall|think|note|task|macro|done|memory|plan|ask|reply|speak)")
    private val secretKey = Regex("(?i)(token|password|passcode|secret|api[_-]?key|authorization|bearer|otp|pin)")
    private val secretValue = Regex("[A-Za-z0-9_\\-]{32,}")
    const val PREFIX = "auto "

    fun usable(tool: String) = tool.isNotBlank() && !avoid.containsMatchIn(tool)

    fun safeArgs(args: JSONObject): Boolean = args.keys().asSequence().none { k ->
        secretKey.containsMatchIn(k) || (args.opt(k) as? String)?.let { secretValue.containsMatchIn(it) } == true
    }

    fun clean(steps: List<Step>): List<Step> = steps.filter { usable(it.tool) && safeArgs(it.args) }.take(10)

    fun signature(steps: List<Step>) = steps.joinToString(">") { it.tool + it.args.toString() }

    fun toMacro(steps: List<Step>): JSONArray = JSONArray().also { arr ->
        steps.forEachIndexed { i, s ->
            val o = JSONObject().put("stepIndex", i + 1).put("tool", s.tool).put("arguments", s.args).put("requiredVerification", true)
            if (i > 0) o.put("dependsOn", i)
            arr.put(o)
        }
    }

    /** Pure core: given the stored candidate (or null) and this run, what to store and whether to promote. */
    data class Verdict(val signature: String, val count: Int, val promote: Boolean)

    fun judge(prevSignature: String?, prevCount: Int, steps: List<Step>): Verdict? {
        if (steps.size !in 2..10) return null
        val sig = signature(steps)
        val count = if (sig == prevSignature) prevCount + 1 else 1
        return Verdict(sig, count, count >= 2)
    }

    /**
     * Skill evolution v2: the same sequence of tools with different arguments is still one skill. [slots] lists which
     * arguments changed between runs ("step:key"); those are the parts to fill from the new request, the rest stay fixed.
     */
    data class Pattern(val shape: String, val n: Int, val last: List<JSONObject>, val slots: Set<String>) {
        val learned: Boolean get() = n >= 2
        fun describe(): String = shape.replace(">", " → ") + if (slots.isEmpty()) "" else " (vary: " + slots.sorted().joinToString(", ") + ")"
    }

    fun shape(steps: List<Step>) = steps.joinToString(">") { it.tool }

    /** Pure: fold this run into the previous pattern for the same kind of request. A different tool sequence starts over. */
    fun evolve(prev: Pattern?, steps: List<Step>): Pattern? {
        if (steps.size !in 2..10) return null
        val sh = shape(steps)
        val args = steps.map { it.args }
        if (prev == null || prev.shape != sh) return Pattern(sh, 1, args, emptySet())
        val slots = prev.slots.toMutableSet()
        steps.forEachIndexed { i, st ->
            val before = prev.last.getOrNull(i) ?: return@forEachIndexed
            val keys = before.keys().asSequence().toSet() + st.args.keys().asSequence().toSet()
            keys.filter { before.opt(it)?.toString() != st.args.opt(it)?.toString() }.forEach { slots.add("${i + 1}:$it") }
        }
        return Pattern(sh, prev.n + 1, args, slots)
    }

    private fun savePattern(c: Context, gist: String, p: Pattern) {
        prefs(c).edit().putString("pattern:$gist", JSONObject().put("shape", p.shape).put("n", p.n)
            .put("last", JSONArray(p.last)).put("slots", JSONArray(p.slots.toList())).toString()).apply()
    }

    private fun loadPattern(raw: String?): Pattern? = runCatching {
        val o = JSONObject(raw ?: return null)
        val last = o.getJSONArray("last"); val sl = o.getJSONArray("slots")
        Pattern(o.getString("shape"), o.getInt("n"), (0 until last.length()).map { last.getJSONObject(it) }, (0 until sl.length()).map { sl.getString(it) }.toSet())
    }.getOrNull()

    private fun prefs(c: Context) = c.getSharedPreferences("orion_skill_learner", Context.MODE_PRIVATE)

    /** Call after a run that had no failures. Returns the macro name when a skill was just learned. */
    @Synchronized fun observe(c: Context, request: String, ran: List<Step>): String? {
        val gist = ExperiencePolicy.gist(request)
        if (gist.isBlank()) return null
        val steps = clean(ran)
        if (steps.size != ran.size) return null // part of the run was not safe to replay: learn nothing from it
        val prev = runCatching { JSONObject(prefs(c).getString(gist, null) ?: "") }.getOrNull()
        evolve(loadPattern(prefs(c).getString("pattern:$gist", null)), steps)?.let { savePattern(c, gist, it) }
        val v = judge(prev?.optString("sig"), prev?.optInt("n") ?: 0, steps) ?: return null
        prefs(c).edit().putString(gist, JSONObject().put("sig", v.signature).put("n", v.count).toString()).apply()
        if (!v.promote) return null
        val name = PREFIX + gist
        if (!MacroStore.save(c, name, toMacro(steps))) return null
        runCatching { ExperienceStore.recordSuccess(c, request, steps.map { it.tool }) }
        return name
    }

    /** A line for the prompt when a learned skill matches this request. */
    fun hint(c: Context, request: String): String {
        val gist = ExperiencePolicy.gist(request)
        if (gist.isBlank()) return ""
        val match = runCatching { MacroStore.names(c) }.getOrDefault(emptyList())
            .filter { it.startsWith(PREFIX) }
            .firstOrNull { MemoryRanking.similarity(it.removePrefix(PREFIX).trim(), gist) >= 0.6 } ?: return patternHint(c, gist)
        return "KNOWN SKILL: I have done this kind of task the same way twice and it worked. Run macro_run \"$match\" first and verify the result; " +
            "if a step fails, do the task normally and say what changed."
    }

    /** A learned pattern (same tools, different arguments) for a request like this one, as a prompt line. */
    private fun patternHint(c: Context, gist: String): String {
        val best = prefs(c).all.entries.asSequence()
            .filter { it.key.startsWith("pattern:") }
            .mapNotNull { e -> loadPattern(e.value as? String)?.takeIf { it.learned }?.let { p -> Triple(MemoryRanking.similarity(e.key.removePrefix("pattern:"), gist), p, e.key) } }
            .filter { it.first >= 0.6 }
            .maxByOrNull { it.first } ?: return ""
        return "KNOWN PATTERN: tasks like this worked ${best.second.n} times with this tool order: ${best.second.describe()}. " +
            "Follow that order, fill the varying arguments from this request, and verify the result; change course if a step fails."
    }
}
