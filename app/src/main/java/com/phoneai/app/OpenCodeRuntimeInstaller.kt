package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/** Installs and drives OpenCode's official CLI in the Alpine ARM64 guest, for the owner's own OpenCode account. */
internal class OpenCodeRuntimeInstaller(context: Context) {
    private val runtime = LinuxRuntimeInstaller(context.applicationContext)

    companion object {
        const val BIN = "/root/.opencode/bin/opencode"
        private const val CONFIG = "/root/.config/opencode/opencode.json"
        private const val installCommand = """
            set -eu
            apk add --no-cache bash curl ca-certificates jq libgcc libstdc++ ripgrep util-linux-misc
            curl -fsSL https://opencode.ai/install -o /tmp/orion-opencode-install.sh
            bash /tmp/orion-opencode-install.sh
            test -x /root/.opencode/bin/opencode
            /root/.opencode/bin/opencode --version
            rm -f /tmp/orion-opencode-install.sh
        """
        private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007|\u001B[()][A-Z0-9]|\u001B|\r")
        fun clean(line: String): String = ansi.replace(line, "").replace("/bin/sh: can't access tty; job control turned off", "")

        /** Owner-pasted OpenCode API key, written exactly where `opencode auth login` would store it. Validated so it can never break out of the command. */
        fun validKey(key: String): Boolean = key.matches(Regex("[A-Za-z0-9._-]{16,300}"))

        const val DEFAULT_FREE_MODEL = "big-pickle"

        /** Zen's free tier: ids ending in "-free" plus the long-standing free `big-pickle`. Anything else is treated as paid and never used. */
        fun isFree(id: String?): Boolean {
            val m = id?.trim()?.removePrefix("opencode/")?.lowercase().orEmpty()
            return m == DEFAULT_FREE_MODEL || m.endsWith("-free")
        }

        /** `big-pickle` becomes `opencode/big-pickle`; an id that already names a provider is left alone. */
        fun fullModel(model: String?): String? = model?.trim()?.takeIf { it.isNotBlank() }?.let { if ("/" in it) it else "opencode/$it" }

        /** Parses one `opencode run --format json` line: text delta, error message, or null when it is not an event. */
        data class Event(val type: String, val text: String, val error: String)
        fun parseEvent(line: String): Event? = runCatching {
            val o = JSONObject(clean(line).trim())
            val type = o.optString("type")
            val part = o.optJSONObject("part")
            val err = o.optJSONObject("error")
            Event(type, part?.optString("text").orEmpty().takeIf { type == "text" }.orEmpty(),
                err?.optJSONObject("data")?.optString("message").orEmpty().ifBlank { err?.optString("message").orEmpty() })
        }.getOrNull()

        fun looksUnauthenticated(text: String): Boolean =
            Regex("(?i)(unauthori[sz]ed|not logged in|no credentials|please (log ?in|sign in)|auth login|invalid api key|401)").containsMatchIn(text)
    }

    fun install(onOutput: (String) -> Unit = {}, shouldStop: () -> Boolean = { false }): Result<Unit> = runCatching {
        if (!runtime.isReady(LinuxRuntimePolicy.productionManifest)) runtime.install(LinuxRuntimePolicy.productionManifest).getOrThrow()
        val probe = runtime.execute(LinuxRuntimePolicy.productionManifest, "test -x '$BIN' && command -v script", timeoutMs = 15_000L)
        if (probe.startsWith("exit=0")) return@runCatching Unit
        val result = runtime.execute(LinuxRuntimePolicy.productionManifest, installCommand, timeoutMs = 600_000L, onOutput = onOutput, shouldStop = shouldStop)
        check(result.startsWith("exit=0")) { result.takeLast(4_000) }
    }

    /** `opencode auth login` needs a terminal for its prompts, so it runs under `script`, which supplies a pty. The owner answers in the app. */
    fun openLoginSession(workspaceHostPath: String): LinuxCommandSession {
        val config = runtime.interactiveLaunchConfig(workspaceHostPath)
        return LinuxCommandSession.start(config, listOf("script", "-qec", "stty cols 90 rows 30 2>/dev/null; TERM=xterm-256color $BIN auth login -p opencode", "/dev/null"))
    }

    /** The same file `opencode auth login` writes for an API-key provider; used when the pasted-key route is simpler than the terminal prompts. */
    fun saveApiKey(key: String) {
        require(validKey(key)) { "That does not look like an OpenCode key." }
        val d = "${'$'}"
        val command = """
            set -eu
            mkdir -p /root/.local/share/opencode
            f=/root/.local/share/opencode/auth.json
            [ -f ${d}f ] || echo '{}' > ${d}f
            jq --arg k '$key' '.opencode = {"type":"api","key":${d}k}' ${d}f > ${d}f.tmp
            mv ${d}f.tmp ${d}f
            chmod 600 ${d}f
        """.trimIndent()
        val r = runtime.execute(LinuxRuntimePolicy.productionManifest, command, timeoutMs = 30_000L)
        check(r.startsWith("exit=0")) { "Could not store the OpenCode key: " + r.takeLast(300).replace(key, "***") }
    }

    fun listModels(workspaceHostPath: String): List<String> {
        val session = LinuxCommandSession.start(runtime.interactiveLaunchConfig(workspaceHostPath), listOf(BIN, "models", "opencode"))
        val out = StringBuilder()
        val deadline = System.currentTimeMillis() + 60_000L
        try {
            while ((session.isAlive() || session.hasPendingOutput()) && System.currentTimeMillis() < deadline) {
                val line = session.readLine(500L)
                if (line != null) out.append(clean(line)).append('\n') else session.readStderrLine(20L)
            }
            check(!session.isAlive()) { "OpenCode model discovery timed out." }
            check(session.exitCodeOrNull() == 0) { "OpenCode model discovery failed. Sign in first." }
            return out.lineSequence().map { it.trim().removePrefix("opencode/") }.filter { it.matches(Regex("[A-Za-z0-9._:-]{2,80}")) && isFree(it) }.distinct().toList()
        } finally { session.close() }
    }

    private fun configureBridge(serverName: String, serverUrl: String) {
        require(serverName.matches(Regex("orion_phoneai_[a-f0-9]{12}"))) { "Invalid temporary Orion MCP server name." }
        require(serverUrl.startsWith("http://127.0.0.1:")) { "Orion MCP bridge must remain loopback-only." }
        val d = "${'$'}"
        val command = """
            set -eu
            mkdir -p /root/.config/opencode
            [ -f $CONFIG ] || printf '{}' > $CONFIG
            jq --arg n '$serverName' --arg u '$serverUrl' '(.mcp // {}) as ${d}m | .mcp = (${d}m | with_entries(select(.key | startswith("orion_phoneai_") | not))) | .mcp[${d}n] = {"type":"remote","url":${d}u,"enabled":true} | .permission = {"edit":"allow","bash":"allow","webfetch":"allow"}' $CONFIG > $CONFIG.tmp
            mv $CONFIG.tmp $CONFIG
        """.trimIndent()
        val r = runtime.execute(LinuxRuntimePolicy.productionManifest, command, timeoutMs = 30_000L)
        check(r.startsWith("exit=0")) { "Could not configure Orion's OpenCode tool bridge: " + r.takeLast(800) }
    }

    private fun clearBridge(serverName: String) {
        val d = "${'$'}"
        runCatching {
            runtime.execute(LinuxRuntimePolicy.productionManifest,
                "[ -f $CONFIG ] && jq --arg n '$serverName' 'del(.mcp[${d}n])' $CONFIG > $CONFIG.tmp && mv $CONFIG.tmp $CONFIG || true", timeoutMs = 5_000L)
        }
    }

    fun runPrompt(
        workspaceHostPath: String, prompt: String, model: String? = null,
        tools: List<ToolDefinition> = emptyList(), onToolCall: ((String, JSONObject) -> String)? = null,
        onDelta: ((String) -> Unit)? = null, onSession: ((LinuxCommandSession) -> Unit)? = null
    ): String {
        val bridge = if (tools.isNotEmpty() && onToolCall != null) AntigravityOrionMcpBridge(tools) { n, a -> onToolCall(n, a) } else null
        try {
            bridge?.let { configureBridge(it.serverName, it.serverUrl) }
            val argv = mutableListOf(BIN, "run", "--format", "json")
            fullModel(model?.takeIf { isFree(it) } ?: DEFAULT_FREE_MODEL)?.let { argv += listOf("-m", it) }
            argv += prompt
            val session = LinuxCommandSession.start(runtime.interactiveLaunchConfig(workspaceHostPath), argv)
            try {
                onSession?.invoke(session)
                val output = StringBuilder(); val diagnostics = StringBuilder()
                var failure = ""
                val deadline = System.currentTimeMillis() + 300_000L
                while ((session.isAlive() || session.hasPendingOutput()) && System.currentTimeMillis() < deadline) {
                    val line = session.readLine(500L)
                    if (line == null) { session.readStderrLine(20L)?.let { diagnostics.append(clean(it)).append('\n') }; continue }
                    val e = parseEvent(line)
                    if (e == null) { diagnostics.append(clean(line)).append('\n'); continue }
                    if (e.error.isNotBlank()) failure = e.error
                    if (e.text.isNotBlank()) { output.append(e.text); onDelta?.invoke(e.text) }
                }
                check(!session.isAlive()) { "OpenCode model request timed out." }
                val all = diagnostics.toString() + failure
                if (failure.isNotBlank() && output.isEmpty()) {
                    error(if (looksUnauthenticated(all)) "OpenCode requires account sign-in. $failure".take(400) else "OpenCode: ${failure.take(400)}")
                }
                var response = output.toString().trim()
                if (response.isBlank() && session.exitCodeOrNull() == 0) response = diagnostics.toString().trim() // plain-text fallback
                check(session.exitCodeOrNull() == 0 || response.isNotBlank()) {
                    if (looksUnauthenticated(all)) "OpenCode requires account sign-in." else "OpenCode model request failed: " + all.take(400)
                }
                check(response.isNotBlank()) { "OpenCode returned no model response." }
                return response
            } finally { session.close() }
        } finally {
            bridge?.let { it.close(); clearBridge(it.serverName) }
        }
    }
}
