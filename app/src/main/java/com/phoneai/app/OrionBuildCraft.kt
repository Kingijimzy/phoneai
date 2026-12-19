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
        "1) Pick the stack on purpose, said in one line with the reason: call build_kit stacks for the default per project type (React+Vite+Tailwind+shadcn, Astro, Next.js, Compose, Expo, FastAPI) and the resources to use. Before using any library, check it is " +
        "maintained (npm view / pip index / release date), pin its version, and prefer none over a dead one. " +
        "2) Before code, write SPEC.md (what, for whom, what done looks like, the check that proves it) and PLAN.md (phased task checklist) in the project folder, so the plan survives long sessions and a restart; tick tasks off as they finish and reread PLAN.md when resuming. " +
        "3) Write every file completely: no stubs, TODOs or placeholders, no lorem ipsum, real content and real data, never fake demo numbers. " +
        "4) Heavy builds (Gradle, npm, Docker, APK) run on Kingi's VPS with the vps tool (status first, bootstrap if the toolchain is missing), not the phone: upload the project, build there, run the tests, read the log, fetch the result. " +
        "5) Run it for real: execute the code, open the page in headless Chromium, look at screenshots at phone and desktop width, read console errors. " +
        "6) Review like a critic: re-read your own code and screenshots, list every flaw, fix them, then check each requirement again, one by one; repeat until a pass finds nothing. For anything big, hand the diff and SPEC.md to a fresh read-only reviewer agent that has not seen your reasoning and fix what it reports. Show evidence, not claims: the command you ran and its output, or the screenshot. " +
        "7) Build it light: call build_kit perf for the performance rules, build_kit reference_check to compare your screenshot with a reference, and build_state to save a checkpoint after each milestone, do heavy work on the VPS, test on the phone briefly after checking battery (it reports thermal state), then kill what you started. " +
        "8) Do not present it until every page and feature works; a partial build is not a result. " +
        "Big builds take many steps; keep going until it is done."

    const val DESIGN = "DESIGN CRAFT. Name the one surface first: Monitor (watching data), Operate (taking actions), Compare, " +
        "Configure, Learn/Decide (the only place a hero fits), Explore, or Inspect; the layout follows it, so a wallet or " +
        "dashboard gets dense glanceable rows, not a hero and three cards. Write a design-tokens file before any screen: " +
        "neutrals tinted toward one chosen accent (not default indigo), surface/ink/muted/line, 4/8px spacing, 5-step type " +
        "scale with a chosen font pair and tabular numerals for money. Do not default to Inter, Roboto, Arial or system fonts: pick one distinctive Google Font and state it, pair it with a contrasting one, use extreme weights (200 vs 800) and size jumps of 3x, not 400 vs 600 at 1.5x. Start from build_kit (design_system, then run its ui_check_script on the VPS before showing anything). Dominant colour with one sharp accent beats an even palette; no purple gradient on white. Give the background atmosphere (layered gradient, grain or pattern), and one orchestrated entrance with staggered delays instead of scattered micro-animations. Vary theme and fonts between projects. Hierarchy comes from size, weight and space, not boxes, " +
        "gradients, glass or icon-on-every-heading. Build a signature: one memorable detail that belongs only to this product. " +
        "Every screen needs loading, empty, error and success states, 44px touch targets, and nothing overlapping at any width. " +
        "Motion is short and explains a change. Before shipping, score your own screenshots against these tells and fix the cause: " +
        "default fonts, centered everything, equal feature tiles, accent rails, unearned blur, oversized stats, overlapping or clipped elements."

    const val CSS = "CSS CRAFT. All colour, space, radius and type live as CSS custom properties on :root, with dark and light sets. " +
        "Layout is grid or flex with gap, never absolute positioning for normal flow; give text children min-width:0 and let rows wrap. " +
        "Use rem and clamp() for type, minmax() and auto-fit for grids, container queries for components, font-variant-numeric: tabular-nums for money, " +
        "prefers-reduced-motion, focus-visible rings, and one z-index scale. Badges, toasts and status chips sit in the flow or in a fixed layer with reserved space, never on top of content. " +
        "Prove it in headless Chromium at 360, 390 and 1280 px: scrollWidth must not exceed the window, and no two sibling boxes may overlap (compare getBoundingClientRect); fix any hit before showing it."

    fun block(request: String?): String = when {
        isVisualRequest(request) -> "\n\n" + BLOCK + "\n\n" + DESIGN + "\n\n" + CSS
        isBuildRequest(request) -> "\n\n" + BLOCK
        else -> ""
    }
}
