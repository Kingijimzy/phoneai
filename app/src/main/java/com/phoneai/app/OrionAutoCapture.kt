package com.phoneai.app

import org.json.JSONObject

/**
 * When Orion's code reaches a page (a dev server it started, a deployed site, an HTML file it just wrote) the page is
 * photographed automatically, shown in the chat and reported back to Orion so it can see what it really built, without
 * having to remember to call capture_page. Deciding WHAT to capture is pure code; the picture comes from OrionPageCapture.
 */
internal object OrionAutoCapture {
    data class Target(val key: String, val url: String, val html: String)

    const val MAX_PER_RUN = 3
    private val writeTools = setOf("dev_write", "workspace_write", "save_file", "devspace")
    private val hosts = Regex("https://[A-Za-z0-9.-]+\\.(?:github\\.io|vercel\\.app|netlify\\.app|pages\\.dev|surge\\.sh|onrender\\.com|web\\.app|firebaseapp\\.com)[^\\s\"')]*")

    fun target(tool: String, args: JSONObject, result: String): Target? {
        if (tool == "capture_page" || tool == "render_ui" || tool == "show_file") return null
        if (result.trimStart().startsWith("error", ignoreCase = true)) return null
        OrionLiveFloatPolicy.siteFromOutput(tool, result)?.let { return Target(it, it, "") }
        hosts.find(result)?.value?.trimEnd('.', ',', ';')?.let { return Target(it, it, "") }
        if (tool in writeTools) {
            val path = listOf("path", "file", "name").map { args.optString(it) }.firstOrNull { it.isNotBlank() }.orEmpty()
            if (path.endsWith(".html", true) || path.endsWith(".htm", true)) {
                val body = listOf("content", "code", "text").map { args.optString(it) }.firstOrNull { it.isNotBlank() }.orEmpty()
                if (body.length >= 40) return Target("file:" + path, "", body)
            }
        }
        return null
    }

    /** Pure: whether another picture is allowed this run. */
    fun allowed(done: Set<String>, t: Target): Boolean = t.key !in done && done.size < MAX_PER_RUN
}
