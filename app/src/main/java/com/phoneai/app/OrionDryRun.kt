package com.phoneai.app

import java.io.File

/**
 * Predicts, from the command text and the real workspace, what a shell command is about to do wrong: a script that is not
 * there, a server that would block the shell forever, a prompt that would hang waiting for a keypress, a port already taken.
 * Advisory like Foresight: the note rides on the result, so the next decision already knows. It never vetoes.
 */
internal object OrionDryRun {
    private val SCRIPT = Regex("(?:^|[;&|]\\s*)(?:python3?|node|bash|sh)\\s+(?:-[\\w-]+\\s+)*([^\\s;&|<>\"']+\\.(?:py|js|mjs|sh))")
    private val SERVER = Regex("http\\.server|\\bflask run\\b|\\buvicorn\\b|\\bnpm\\s+(?:run\\s+)?(?:start|dev)\\b|\\bvite\\b|\\bnext dev\\b|\\bstreamlit run\\b|\\bphp -S\\b|\\bnpx serve\\b|\\bserve\\s+-")
    private val DETACHED = Regex("&\\s*(?:;|\$)|\\bnohup\\b|\\bsetsid\\b|\\bdisown\\b|\\btimeout\\s+\\d")
    private val PORT = Regex("(?:--port[= ]|-p\\s+|http\\.server\\s+|:)(\\d{4,5})\\b")
    private val APT = Regex("\\b(?:apt|apt-get)\\s+(?:install|upgrade|remove|dist-upgrade)\\b")
    private val EDITOR = Regex("^\\s*(?:vim?|nano|emacs|less|more|top|htop|man)\\b")

    /** Pure: warnings for [command]. [scriptExists] takes a relative path; [portOpen] says whether something already answers. */
    fun predict(command: String, scriptExists: (String) -> Boolean, portOpen: (Int) -> Boolean): List<String> {
        val c = command.trim()
        if (c.isEmpty() || c.length > 4000) return emptyList()
        val out = ArrayList<String>()
        if (!c.contains("cd ")) SCRIPT.find(c)?.groupValues?.get(1)?.let { f ->
            val rel = f.removePrefix("/workspace/").removePrefix("./")
            if (!rel.startsWith("/") && !scriptExists(rel)) out += "no file named $rel anywhere in the workspace: write it first or check the name with ls"
        }
        val server = SERVER.containsMatchIn(c)
        if (server && !DETACHED.containsMatchIn(c))
            out += "this starts a server that never exits, so the shell will block until it times out: start it with bg_job (or add & and check it answers)"
        if (server) PORT.find(c)?.groupValues?.get(1)?.toIntOrNull()?.let { p ->
            if (p >= 1024 && portOpen(p)) out += "port $p already answers, so a server is up there: use another port or stop that one first"
        }
        if (APT.containsMatchIn(c) && !Regex("\\s-\\w*y\\b|--yes|-qq").containsMatchIn(c)) out += "apt will wait for a yes at a prompt and hang: add -y"
        if (Regex("\\bgit commit\\b").containsMatchIn(c) && !Regex("\\s-\\w*m\\b|--message|-F\\b|--no-edit").containsMatchIn(c)) out += "git commit without -m opens an editor and hangs"
        if (Regex("\\bnpm init\\b").containsMatchIn(c) && !Regex("\\s-y\\b|--yes").containsMatchIn(c)) out += "npm init asks questions and hangs: add -y"
        if (EDITOR.containsMatchIn(c)) out += "an interactive program has no keyboard here and will hang: read or write the file with workspace_read / workspace_write instead"
        return out.distinct()
    }

    fun note(issues: List<String>): String =
        if (issues.isEmpty()) "" else "\n[PREDICTED by the app before it ran] " + issues.take(3).joinToString("; ") + "."

    /** Is a file with this relative path, or this file name, anywhere in the workspace (bounded walk). */
    fun workspaceHas(ws: File, rel: String): Boolean = runCatching {
        if (File(ws, rel).exists()) return@runCatching true
        val name = rel.substringAfterLast('/')
        ws.walkTopDown().maxDepth(4).onEnter { !it.name.startsWith(".") && it.name != "node_modules" }.take(4000).any { it.name == name }
    }.getOrDefault(true)
}
