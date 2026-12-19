package com.phoneai.app

import android.content.Context

/**
 * One compact, rebuilt-every-turn picture of what Orion can do right now: tool families, what is running,
 * which machines are linked, which skills are learned, what is failing, how the phone is. It is his ground truth
 * about himself, so he does not forget a capability or contradict himself about what he has.
 */
internal object OrionSelfMap {
    data class Inputs(
        val toolNames: List<String>,
        val workersRunning: Int,
        val jobsRunning: Int,
        val peers: List<String>,
        val skills: Int,
        val toolHealth: String,
        val phoneNote: String?
    )

    /** Pure: group tool names by their leading word, biggest families first. */
    fun families(names: List<String>, max: Int = 14): List<Pair<String, Int>> =
        names.groupBy { it.substringBefore('_') }.map { it.key to it.value.size }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(max)

    fun render(i: Inputs): String = buildString {
        append("CAPABILITY MAP (rebuilt this turn; your ground truth about yourself):\n")
        append("- Tools: ${i.toolNames.size} registered. Families: ")
        append(families(i.toolNames).joinToString(", ") { (family, count) ->
            val samples = i.toolNames.filter { it.substringBefore('_') == family }.sorted().take(4).joinToString("/")
            "$family($count: $samples)"
        })
        append(". Anything not in your schemas: capability_search, then capability_load.\n")
        append("- Running now: ${i.workersRunning} worker(s), ${i.jobsRunning} background job(s).\n")
        append("- Linked machines: ").append(if (i.peers.isEmpty()) "none paired (mesh pair to add one)" else i.peers.joinToString(", ")).append(".\n")
        append("- Learned skills: ${i.skills}.\n")
        if (i.toolHealth.isNotBlank()) append("- Tool health: ").append(i.toolHealth.lines().first().take(160)).append('\n')
        i.phoneNote?.let { append("- Phone: ").append(it.take(200)).append('\n') }
        append("If this map and any other text disagree about what you have, trust this map and say which was wrong. Never claim you lack something listed here; never claim something that is not.")
    }

    fun build(c: Context): String = runCatching {
        render(Inputs(
            toolNames = ToolRegistry.all.map { it.name },
            workersRunning = OrionWorkers.runningCount(),
            jobsRunning = runCatching { LinuxJobs.runningCount() }.getOrDefault(0),
            peers = runCatching { OrionMeshLink.peers(c).map { it.name } }.getOrDefault(emptyList()),
            skills = runCatching { MacroStore.names(c).size }.getOrDefault(0),
            toolHealth = runCatching { OrionToolHealth.section(c) }.getOrDefault(""),
            phoneNote = OrionThermal.read(c)
        ))
    }.getOrDefault("")
}
