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

    private fun prefs(c: Context) = c.getSharedPreferences("orion_skill_learner", Context.MODE_PRIVATE)

    /** Call after a run that had no failures. Returns the macro name when a skill was just learned. */
    @Synchronized fun observe(c: Context, request: String, ran: List<Step>): String? {
        val gist = ExperiencePolicy.gist(request)
        if (gist.isBlank()) return null
        val steps = clean(ran)
        if (steps.size != ran.size) return null // part of the run was not safe to replay: learn nothing from it
        val prev = runCatching { JSONObject(prefs(c).getString(gist, null) ?: "") }.getOrNull()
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
            .firstOrNull { MemoryRanking.similarity(it.removePrefix(PREFIX).trim(), gist) >= 0.6 } ?: return ""
        return "KNOWN SKILL: I have done this kind of task the same way twice and it worked. Run macro_run \"$match\" first and verify the result; " +
            "if a step fails, do the task normally and say what changed."
    }
}
