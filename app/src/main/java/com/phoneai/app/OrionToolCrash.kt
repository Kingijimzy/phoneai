package com.phoneai.app

/** What the model reads when a tool itself threw, so it can tell a tool fault from a lost AI connection. */
internal object OrionToolCrash {
    fun result(tool: String, e: Throwable): String {
        val detail = (e.message ?: e.javaClass.simpleName).replace(Regex("\\s+"), " ").trim().take(240)
        val hint = when {
            detail.contains("guest command", true) ->
                "The command was too large or malformed for the Linux runtime. Write big files with workspace_write and run short commands."
            e is OutOfMemoryError || detail.contains("memory", true) -> "It ran out of memory. Use smaller input."
            else -> "Try another route or smaller input; do not repeat the same call."
        }
        return "error: the $tool tool crashed (${e.javaClass.simpleName}: $detail). This is a fault in the tool, not the AI connection. $hint"
    }
}
