package com.phoneai.app

/**
 * What separates a finished project from a quick sketch. It is added to Orion's brief only when the request is to build
 * something (a site, app, page, game, script, design), so everyday chat stays light. It states the standard and the
 * order of work; it never limits what he is allowed to do.
 */
internal object OrionBuildCraft {
    private val intent = Regex("""(?i)\b(build|create|make|design|code|develop|implement|write|generate|redesign|prototype|polish|rebuild|revamp)\b.{0,60}\b(site|website|web ?page|page|app|application|game|dashboard|ui|interface|landing|portfolio|script|tool|project|component|screen|bot|api|backend|frontend|plugin|extension|program)\b""")

    fun isBuildRequest(request: String?): Boolean = !request.isNullOrBlank() && intent.containsMatchIn(request)

    private val visual = Regex("""(?i)\b(site|website|web ?page|page|app|application|game|dashboard|ui|ux|interface|landing|portfolio|screen|layout|design|wallet|store|shop|theme|component)\b""")

    fun isVisualRequest(request: String?): Boolean = isBuildRequest(request) && visual.containsMatchIn(request.orEmpty())

    const val BLOCK = "BUILD CRAFT. This is a build request: work like a senior engineer and designer, never rushed. " +
        "1) Pick the stack on purpose, said in one line with the reason: web = plain HTML/CSS/JS or Vite+TypeScript; " +
        "Android = Kotlin + Compose Material3; backend = Python FastAPI or Node. Before using any library, check it is " +
        "maintained (npm view / pip index / release date), pin its version, and prefer none over a dead one. " +
        "2) Decide the full file list and the finished shape first. " +
        "3) Write every file completely: no stubs, TODOs or placeholders, no lorem ipsum, real content and real data, never fake demo numbers. " +
        "4) Heavy builds (Gradle, npm, Docker, APK) run on the VPS, not the phone: build there, run the tests, read the log. " +
        "5) Run it for real: execute the code, open the page in headless Chromium, look at screenshots at phone and desktop width, read console errors. " +
        "6) Fix what you saw, then check each requirement again, one by one. " +
        "7) Do not present it until every page and feature works; a partial build is not a result. " +
        "Big builds take many steps; keep going until it is done."

    const val DESIGN = "DESIGN CRAFT. Name the one surface first: Monitor (watching data), Operate (taking actions), Compare, " +
        "Configure, Learn/Decide (the only place a hero fits), Explore, or Inspect; the layout follows it, so a wallet or " +
        "dashboard gets dense glanceable rows, not a hero and three cards. Write a design-tokens file before any screen: " +
        "neutrals tinted toward one chosen accent (not default indigo), surface/ink/muted/line, 4/8px spacing, 5-step type " +
        "scale with a chosen font pair and tabular numerals for money. Hierarchy comes from size, weight and space, not boxes, " +
        "gradients, glass or icon-on-every-heading. Build a signature: one memorable detail that belongs only to this product. " +
        "Every screen needs loading, empty, error and success states, 44px touch targets, and nothing overlapping at any width. " +
        "Motion is short and explains a change. Before shipping, score your own screenshots against these tells and fix the cause: " +
        "default fonts, centered everything, equal feature tiles, accent rails, unearned blur, oversized stats, overlapping or clipped elements."

    fun block(request: String?): String = when {
        isVisualRequest(request) -> "\n\n" + BLOCK + "\n\n" + DESIGN
        isBuildRequest(request) -> "\n\n" + BLOCK
        else -> ""
    }
}
