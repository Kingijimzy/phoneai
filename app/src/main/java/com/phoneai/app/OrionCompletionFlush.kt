package com.phoneai.app

/**
 * When a run used tools but the model's closing message came back empty, the owner used to get a generic greeting or
 * nothing, while the work (a written file) sat there unmentioned. This builds a truthful closing note from what the app
 * saw: which files were written and which tools ran. It says the note comes from the app, not from the model.
 */
internal object OrionCompletionFlush {
    /** Null when no tool ran (nothing to report). */
    fun summary(toolsCalled: List<String>, filesWritten: List<String>, endNote: String? = null): String? {
        val tools = toolsCalled.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (tools.isEmpty()) return null
        val files = filesWritten.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val lead = if (endNote != null) "$endNote The model sent no closing message, so this note is from the app." else "Done. The model sent no closing message, so this note is from the app."
        return if (files.isNotEmpty()) {
            val shown = files.take(5).joinToString(", ") + if (files.size > 5) " and ${files.size - 5} more" else ""
            "$lead I wrote: $shown. Open it from Code Space under Projects, or ask me to run or preview it."
        } else {
            "$lead I ran: " + tools.take(6).joinToString(", ") + (if (tools.size > 6) " and ${tools.size - 6} more" else "") +
                ". Ask me what came out and I will report from the saved results."
        }
    }
}
