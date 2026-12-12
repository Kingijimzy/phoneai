package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Owns registered-skill discovery and execution-budget validation.
 *
 * Skills are declarative manifests over existing registered tools, not downloaded code.
 * The Agent still owns the conversational task loop; every tool call made by that loop is
 * validated here against the live registered-tool inventory and operational call/time budgets.
 */
internal object OrionSkillsCapabilityExecutor {
    private val supportedTools = setOf("skills_list")

    data class Run(val skillId: String, val startedAt: Long, val callsUsed: Int = 0)

    fun supports(tool: String): Boolean = tool in supportedTools

    fun execute(tool: String, args: JSONObject, context: Context): String = when (tool) {
        "skills_list" -> listText(context)
        else -> "error: skills executor does not implement '$tool'."
    }

    fun listText(context: Context): String {
        val skills = SkillRegistry.list(context)
        if (skills.isEmpty()) return "No skills are registered yet. Open Skills Studio to create a reviewed skill."
        return skills.joinToString("\n") { skill ->
            "${skill.id} [${if (skill.enabled) "ENABLED" else "DISABLED"}] v${skill.version}: ${skill.description} | shared registered tools | no per-tool approval"
        }
    }

    fun list(context: Context): List<PhoneAiSkill> = SkillRegistry.list(context)

    /**
     * Relevant skills, with a track record that is proven bad pushed behind ones that work or are
     * still unproven. Relevance alone kept offering skills that never complete.
     */
    fun discover(context: Context, request: String, limit: Int = 4): List<PhoneAiSkill> {
        val base = SkillRegistry.discover(context, request, limit * 2)
        if (base.size <= 1) return base.take(limit)
        val ranked = base.map { skill -> skill to OrionSkillEvidence.penalty(context, skill.id) }
            .sortedWith(compareByDescending<Pair<PhoneAiSkill, Double>> { it.second })
        return ranked.map { it.first }.take(limit)
    }

    /**
     * Every enabled skill, best track record first. No keyword matching: the model reads the short list and decides
     * what fits the request, so a skill is offered because it exists and works, not because a word overlapped.
     */
    fun offer(context: Context, limit: Int = 8): List<PhoneAiSkill> =
        SkillRegistry.list(context).filter { it.enabled }
            .sortedWith(compareByDescending<PhoneAiSkill> { OrionSkillEvidence.penalty(context, it.id) }.thenBy { it.id })
            .take(limit)

    fun findEnabled(context: Context, id: String): PhoneAiSkill? =
        SkillRegistry.list(context).firstOrNull { it.id == id && it.enabled }

    fun validate(skill: PhoneAiSkill): SkillDecision = SkillRegistry.validate(skill)

    fun beginRun(context: Context, id: String, now: Long = System.currentTimeMillis()): Run? =
        findEnabled(context, id)?.let { Run(it.id, now) }

    fun authorize(
        context: Context,
        run: Run,
        tool: String,
        userApprovedThisCall: Boolean
    ): SkillDecision = SkillRegistry.authorize(
        context = context,
        skillId = run.skillId,
        toolName = tool,
        callsUsed = run.callsUsed,
        elapsedMs = (System.currentTimeMillis() - run.startedAt).coerceAtLeast(0L),
        userApprovedThisRun = userApprovedThisCall
    )

    fun nextCall(run: Run): Run = run.copy(callsUsed = run.callsUsed + 1)
}
