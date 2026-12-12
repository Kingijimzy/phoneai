package com.phoneai.app

/**
 * Turns a failure into the next concrete move. A blocker is rarely the end: a killed process, a missing package,
 * a refused connection or a busy port each have a known way around, so the result Orion reads carries it.
 * Pure text classification: no side effects, no permissions, and it never retries anything by itself.
 */
internal object OrionBlockers {
    private data class Rule(val name: String, val match: Regex, val move: String)

    private val rules = listOf(
        Rule("process killed", Regex("""(?i)guest process was terminated|command cancelled|\bkilled\b|signal 9|exit(ed)? (code|status) 137|sigkill"""),
            "The process was killed (stop request, memory, or the sandbox ending it). Do not rerun the same long command; start it with the bg_job tool so it outlives this reply. Save progress to files first, run long work in the background (nohup cmd > log.txt 2>&1 &), poll the log in short calls, and resume from the files if it dies again. A server you start does not survive past this reply, so test it and finish in the same run."),
        Rule("timeout", Regex("""(?i)timed? ?out|deadline exceeded|exceeded .*timeout"""),
            "It timed out. Split the work into steps under about 5 minutes, raise the command timeout only if one step truly needs it, or start it with the bg_job tool (it keeps running after the reply) and poll its log."),
        Rule("missing command", Regex("""(?i)command not found|no such command"""),
            "A program is missing. Install it (apt-get install -y <pkg>, or pip install --break-system-packages <pkg>, or npm install <pkg>), confirm with which <cmd>, then retry. If install is blocked, use a different tool that does the same job."),
        Rule("missing scientific library", Regex("""(?i)no module named '?(numpy|pandas|scipy|matplotlib|sklearn|scikit)|numpy: absent|cannot import name .* from 'numpy"""),
            "The scientific stack is not installed in this guest. Install it once, in the background because it is large: bg_job start {command:\"apt-get install -y python3-numpy python3-pandas python3-scipy python3-matplotlib\"} on Ubuntu, or apk add py3-numpy py3-pandas py3-scipy on Alpine, then poll its log. Until it finishes, run vectorised work in smaller batches in pure Python."),
        Rule("missing module", Regex("""(?i)modulenotfounderror|no module named|cannot find module|importerror"""),
            "A library is missing. Install it with pip install --break-system-packages <name> (or npm install <name>), then retry the same script."),
        Rule("permission", Regex("""(?i)permission denied|operation not permitted|eacces|read-only file system"""),
            "Permission was refused here. Work inside your own workspace folder instead, chmod the file if you own it, or route this step through the device bridge, Shizuku or the accessibility tools rather than repeating it."),
        Rule("disk full", Regex("""(?i)no space left|disk quota|enospc"""),
            "Storage is full. Delete caches and temp files you created (pip/npm caches, build output, old downloads), then retry."),
        Rule("port busy", Regex("""(?i)address already in use|eaddrinuse|port is already allocated"""),
            "That port is taken, probably by your own earlier server. Kill it by its pid or pick another port."),
        Rule("network blocked", Regex("""(?i)could not resolve host|name or service not known|network is unreachable|connection refused|connection reset|ssl.*(error|handshake)|403 forbidden|enotfound"""),
            "The sandbox network only reaches an allowlist. Use fetch_url or the search tools for web pages, a package registry for packages, and ask Kingi for a file only if the data truly cannot be reached. Do not retry the same blocked host."),
        Rule("rate limited", Regex("""(?i)\b429\b|rate.?limit|too many requests|quota"""),
            "Rate limited. Wait a short while or switch to another provider or route, and do the offline parts of the job meanwhile."),
        Rule("missing path", Regex("""(?i)no such file or directory|enoent|file not found|does not exist"""),
            "That path is wrong. Inside the Linux guest the phone is mapped: workspace = /workspace, shared storage (/storage/emulated/0) = /sdcard, this app's private files (/data/user/0/com.phoneai.app) = /android-app. Host paths like /storage/emulated/0 or /data/user/0 do not exist there; use the mapped ones. Otherwise list the directory, confirm the exact name, then use the real path."),
        Rule("code error", Regex("""(?i)syntaxerror|nameerror|typeerror|traceback \(most recent call last\)|unexpected token|referenceerror|compilation (error|failed)"""),
            "The code itself failed. Read the exact line in the error, fix that line, and rerun; do not rewrite the whole file."),
        Rule("out of memory", Regex("""(?i)out of memory|\boom\b|cannot allocate memory|memoryerror|heap space"""),
            "Out of memory. Process the data in smaller chunks or stream it, and free large variables before the next step."),
        Rule("too large", Regex("""(?i)too large|payload too large|\b413\b|exceeds .*limit|larger than the .*limit"""),
            "It was too large for one go. Fetch or process it in ranges or pages, or from a raw source (raw.githubusercontent.com for repository files), then combine the pieces.")
    )

    /** The matching move for a failed tool result, or null. At most one rule, the first that matches in the order above. */
    fun move(tool: String, result: String): String? {
        val hit = rules.firstOrNull { it.match.containsMatchIn(result.take(4000)) } ?: return null
        return "[BLOCKER HELP — ${hit.name}] ${hit.move} Keep going: pick a way around, don't hand this back unless every route is closed."
    }

    /** Text to append to a failed result; empty when nothing matches. */
    fun hint(tool: String, result: String): String = move(tool, result)?.let { "\n$it" } ?: ""
}
