package com.phoneai.app

/** Plain, neutral wording for what Orion is doing or did. No shouting tags, no internal event names. */
internal object OrionActivityWords {
    private val types = mapOf(
        "request_received" to "Received your request",
        "plan" to "Planning", "planning" to "Planning", "plan_created" to "Plan ready",
        "tool_call" to "Using a tool", "tool_result" to "Tool finished",
        "approval" to "Waiting for your approval", "approval_requested" to "Waiting for your approval",
        "verify" to "Checking the result", "verification" to "Checking the result",
        "response" to "Replied", "answer" to "Replied", "result" to "Result"
    )

    private fun humanize(raw: String): String {
        val words = raw.trim().replace('_', ' ').replace('-', ' ').lowercase().trim()
        return if (words.isEmpty()) "Update" else words.replaceFirstChar { it.uppercase() }
    }

    fun type(raw: String): String = types[raw.trim().lowercase()] ?: humanize(raw)

    fun status(raw: String): String = when (raw.trim().lowercase()) {
        "completed", "complete", "success", "succeeded", "done" -> "Done"
        "running", "active", "started", "in_progress", "working" -> "In progress"
        "failed", "error", "denied" -> "Didn't work"
        "waiting", "pending", "approval", "blocked" -> "Waiting"
        "cancelled", "canceled" -> "Cancelled"
        "" -> ""
        else -> humanize(raw)
    }

    /** "[RECOVERY] The connection dropped" becomes "The connection dropped": tags are internal. */
    fun cleanNote(text: String): String = text.replace(Regex("^\\s*(\\[[A-Z_:]{3,24}]\\s*)+"), "")

    /** Hostname for a compact browser card title; falls back to a plain word. */
    fun site(url: String): String = runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull().takeUnless { it.isNullOrBlank() } ?: "Browser"
}
