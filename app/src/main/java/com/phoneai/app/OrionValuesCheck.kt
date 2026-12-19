package com.phoneai.app

/**
 * The values, made checkable.
 *
 * The entity doctrine lists principles; until now nothing measured a reply against them, so they
 * were decoration. This is a deterministic review of a finished turn — no model call, no opinion —
 * that produces at most a few plain findings. The findings become a journal lesson and a UI hint,
 * never a silent rewrite of something already shown.
 */
internal object OrionValuesCheck {

    data class Finding(val principle: String, val detail: String)

    private val stockOpeners = Regex(
        "(?i)^(sure|certainly|of course|great question|absolutely|no problem|happy to help|i'?d be happy)[!,.]"
    )
    private val machinery = Regex(
        "(?i)\\b(calling|invoking|dispatching)\\b.{0,40}\\b(tool|function|api)\\b|\\bas an ai\\b|\\blanguage model\\b"
    )
    private val permissionSeeking = Regex(
        "(?i)\\b(shall i|should i|would you like me to|do you want me to|may i)\\b"
    )

    fun review(command: String, reply: String, toolsCalled: Collection<String>): List<Finding> {
        if (reply.isBlank()) return emptyList()
        val findings = mutableListOf<Finding>()

        if (toolsCalled.isEmpty() && reply.length > 40 && stockOpeners.containsMatchIn(reply.trim())) {
            findings += Finding("VOICE", "opened with a stock phrase instead of the answer")
        }
        if (machinery.containsMatchIn(reply)) {
            findings += Finding("QUIET OPERATION", "narrated tool machinery or described itself as a model")
        }
        if (permissionSeeking.containsMatchIn(reply) && toolsCalled.isNotEmpty()) {
            findings += Finding("AGENCY", "asked permission after already acting")
        }
        if (toolsCalled.isNotEmpty() && reply.contains("?") && reply.trim().endsWith("?") &&
            permissionSeeking.containsMatchIn(reply)
        ) {
            findings += Finding("DECISIVENESS", "ended on a question when the next step was clear")
        }
        OrionClaimCheck.unbacked(reply, toolsCalled)?.let {
            findings += Finding("TRUTH", "unbacked claim: $it")
        }
        if (command.isNotBlank() && reply.length > 1800 && toolsCalled.isEmpty()) {
            findings += Finding("BREVITY", "long answer with no work behind it")
        }
        return findings
    }

    /** One line for the journal: the first finding, or empty when the turn was clean. */
    fun lesson(command: String, reply: String, toolsCalled: Collection<String>): String =
        review(command, reply, toolsCalled).firstOrNull()?.let { it.principle + ": " + it.detail }.orEmpty()
}