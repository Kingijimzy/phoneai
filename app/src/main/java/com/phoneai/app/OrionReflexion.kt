package com.phoneai.app

/**
 * Reflexion runtime: actor -> evaluator -> reflection -> retry. When every tool in a round failed and the
 * model is about to stop, Orion makes it write a short diagnosis and try a different route instead of
 * reporting failure. Bounded per command so it can never spin.
 */
internal object OrionReflexion {
    const val MAX_REFLECTIONS_PER_COMMAND = 3

    private val failureMarkers = listOf(
        "error:", "exception", "traceback", "failed", "not found", "permission denied", "timed out",
        "refused", "unauthorized", "forbidden", "http 4", "http 5", "exit=1", "exit=2", "exit=126", "exit=127"
    )

    fun looksFailed(result: String): Boolean {
        val t = result.take(600).lowercase().let { benign.replace(it, " ") }
        if (t.isBlank()) return false
        if (t.startsWith("exit 0") || t.startsWith("exit=0") || t.contains("success")) return false
        return failureMarkers.any { it in t }
    }

    /** Phrases that name a failure word only to say there was none ("0 errors", "no failed tests", "build passed, 0 failed"). */
    private val benign = Regex("""(\b0|\bno|\bzero|\bwithout)\s+(errors?|failures?|failed|exceptions?|warnings?)|(errors?|failed|failures?)\s*[:=]\s*0\b""")

    /** True when the round produced results and every one of them failed. */
    fun roundFailed(results: List<String>): Boolean = results.isNotEmpty() && results.all(::looksFailed)

    fun shouldReflect(roundFailed: Boolean, reflectionsUsed: Int, modelWantsToStop: Boolean): Boolean =
        roundFailed && modelWantsToStop && reflectionsUsed < MAX_REFLECTIONS_PER_COMMAND

    private val deliverableTools = setOf(
        "save_file", "dev_write", "workspace_write", "show_file", "image_generate", "studio_preview", "studio_write"
    )

    /** True once this command has already produced something Kingi can look at (a file, a page, an image). */
    fun deliverableBuilt(called: Collection<String>): Boolean = called.any { it in deliverableTools }

    /**
     * When the thing he asked for already exists, a failed follow-up (an extra test, a side check) must not
     * send Orion off solving problems before he has seen the result. Present first; polish after.
     */
    const val PRESENT_FIRST: String =
        "DELIVER FIRST: what Kingi asked you to build already exists. Before any further fixing, show it to him " +
        "(show_file, studio preview, or the run output), say in one or two sentences what it is and where it lives, " +
        "and name the one remaining problem plainly. Fix it after he has the result, or ask if the fix is a big detour.\n"

    fun prompt(attempt: Int, results: List<String>, deliverableBuilt: Boolean = false): String =
        (if (deliverableBuilt) PRESENT_FIRST else "") +
        "[ORION REFLEXION $attempt/$MAX_REFLECTIONS_PER_COMMAND] The last tool round failed:\n" +
            results.take(4).joinToString("\n") { "- " + it.take(300).replace("\n", " ") } +
            "\nDo not give up and do not report failure yet. In one or two sentences diagnose the root cause " +
            "(wrong arguments, missing package, wrong route, permission, bad assumption), then try a DIFFERENT route " +
            "with your tools (install what is missing in the Linux shell, use another tool, fix the input, or write a small " +
            "extension). Only if a different route is genuinely impossible, tell the owner exactly what is blocking and what you tried."
}
