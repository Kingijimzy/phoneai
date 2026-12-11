package com.phoneai.app

/**
 * A map of what kinds of capability Orion has, built live from the tool registry (never hand-written, never
 * keyword-routed). With it Orion reasons "this needs the browser / python / device" and fetches that family on
 * demand with capability_search + capability_load, instead of a developer's regex deciding which tools it sees.
 */
internal object OrionCapabilityMap {
    private const val SAMPLE = 5

    /** family -> tool names. Pure so it is testable without Android. */
    internal fun format(families: Map<String, List<String>>): String {
        val rows = families.filterValues { it.isNotEmpty() }.toSortedMap()
        if (rows.isEmpty()) return ""
        val body = rows.entries.joinToString("\n") { (family, tools) ->
            val sample = tools.sorted().take(SAMPLE).joinToString(", ")
            val more = if (tools.size > SAMPLE) ", +${tools.size - SAMPLE} more" else ""
            "- ${family.lowercase().replace('_', ' ')} (${tools.size}): $sample$more"
        }
        return "CAPABILITY MAP (live from the registry — families of what you can do; not every tool is on your " +
            "tool list). Decide which family the job needs, then capability_search for it and capability_load the " +
            "exact tool; loaded tools are callable at once:\n$body"
    }

    fun summary(): String {
        val families = HashMap<String, MutableList<String>>()
        for (tool in ToolRegistry.all) {
            if (!ToolRegistry.isImplemented(tool.name)) continue
            val backend = OrionCapabilityAdapters.route(tool.name)?.backend ?: continue
            families.getOrPut(backend.name) { mutableListOf() } += tool.name
        }
        return format(families)
    }
}
