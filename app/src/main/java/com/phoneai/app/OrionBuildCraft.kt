package com.phoneai.app

/**
 * What separates a finished project from a quick sketch. It is added to Orion's brief only when the request is to build
 * something (a site, app, page, game, script, design), so everyday chat stays light. It states the standard and the
 * order of work; it never limits what he is allowed to do.
 */
internal object OrionBuildCraft {
    private val intent = Regex("""(?i)\b(build|create|make|design|code|develop|implement|write|generate|redesign|prototype)\b.{0,60}\b(site|website|web ?page|page|app|application|game|dashboard|ui|interface|landing|portfolio|script|tool|project|component|screen|bot|api|backend|frontend|plugin|extension|program)\b""")

    fun isBuildRequest(request: String?): Boolean = !request.isNullOrBlank() && intent.containsMatchIn(request)

    const val BLOCK = "BUILD CRAFT. This is a build request: work like a senior engineer and designer, never rushed. " +
        "1) Decide the full file list and the finished shape first. " +
        "2) Write every file completely: no stubs, TODOs or placeholders, no lorem ipsum, real content. " +
        "3) Run it for real: execute the code, open the page and look at a screenshot. " +
        "4) Fix what you saw, then check each requirement again, one by one. " +
        "5) Do not present it until every page and feature works; a partial build is not a result. " +
        "Design: one clear palette, a type scale, steady spacing, hover, empty and loading states, mobile first. " +
        "Big builds take many steps; keep going until it is done."

    fun block(request: String?): String = if (isBuildRequest(request)) "\n\n" + BLOCK else ""
}
