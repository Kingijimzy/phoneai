package com.phoneai.app

/**
 * Deterministic guard against two habits that slow Orion down: calling something impossible (or too big)
 * before trying it, and ending a reply by asking permission for work that needs none. Pure text checks, so
 * the correction is enforced in code rather than hoped for from a prompt. Irreversible actions (deleting
 * his data, spending money, messaging people as him, merging to main) are never nudged toward "just do it".
 */
internal object OrionPossibilityGuard {
    private val doubt = Regex(
        """(?i)\b(?:not possible|isn'?t possible|is impossible|it'?s impossible|impossible to|not feasible|infeasible|beyond (?:my|what i)|too (?:big|large|complex|complicated|ambitious)|i (?:can'?t|cannot|am unable to|'m unable to|am not able to|'m not able to)\b|unable to (?:do|build|make|create|run|access)|there'?s no way)"""
    )
    private val permissionAsk = Regex(
        """(?i)(?:would you like me to|shall i|do you want me to|want me to|should i (?:go ahead|proceed|start|continue)|let me know (?:if|when) you(?:'d| would)? like me to)[^?\n]{0,160}\?\s*$"""
    )
    private val irreversible = Regex(
        """(?i)\b(?:delete|erase|wipe|format|factory reset|uninstall|pay|purchase|buy|trade|transfer|send (?:it|this|a message|an email)|email (?:him|her|them)|message (?:him|her|them|dana)|merge|push to main|share (?:your|his) (?:secret|key|password))\b|\bsend a message\b"""
    )

    /** True when the reply declares something impossible/too big although no tool was tried this command. */
    fun claimsImpossibleWithoutTrying(reply: String, toolsCalled: Int): Boolean =
        toolsCalled == 0 && reply.length < 1500 && doubt.containsMatchIn(reply)

    /** True when the reply ends by asking leave to do ordinary, reversible work. */
    fun asksUnneededPermission(reply: String): Boolean {
        val t = reply.trim()
        if (t.isEmpty() || !permissionAsk.containsMatchIn(t.takeLast(240))) return false
        return !irreversible.containsMatchIn(t.takeLast(240))
    }

    const val POSSIBILITY_PROMPT: String =
        "That is a claim, not a result. You said it cannot be done (or is too big) without trying. Treat it as possible until a real " +
        "attempt proves otherwise: split the big job into the first small step, run it with your tools (shell, build, search, extension) " +
        "and keep going. Only if a concrete attempt fails, name the exact blocker, what you tried, and the best next route you will take."

    const val PROCEED_PROMPT: String =
        "Do not ask leave for work that needs none. Make the call yourself, do it now, and report what you did. " +
        "Ask only for irreversible things: deleting his data, spending money, messaging other people as him, or merging to main."
}
