package com.phoneai.app

import android.content.Context
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Orion's own build machine: Kingi's VPS over SSH. Heavy work (Gradle/APK builds, npm, Docker, headless browser
 * screenshots) belongs there, not on the phone.
 *   vps {action: status|run|put|get|bootstrap, command?, local?, remote?, timeout?}
 * The password, token or private key sits in the encrypted vault (Prefs.key "vps"); host, port and user are plain prefs.
 * The server's host key is pinned on first use; a changed key stops the call.
 */
internal object OrionVps {
    private const val PREFS = "orion_vps"
    private const val SECRET_ID = "vps"
    private const val MAX_OUT = 60_000

    data class Config(val host: String, val port: Int, val user: String)

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun config(c: Context): Config? {
        val p = prefs(c)
        val host = p.getString("host", "").orEmpty().trim()
        val user = p.getString("user", "").orEmpty().trim()
        if (host.isEmpty() || user.isEmpty()) return null
        return Config(host, p.getInt("port", 22).coerceIn(1, 65535), user)
    }

    fun isConfigured(c: Context): Boolean = config(c) != null && Prefs.hasKey(c, SECRET_ID)

    /** Saves connection details; a blank [secret] keeps the one already in the vault. */
    fun save(c: Context, host: String, port: Int, user: String, secret: String): Boolean {
        prefs(c).edit().putString("host", host.trim()).putInt("port", port).putString("user", user.trim()).remove("hostkey").apply()
        return secret.isBlank() || Prefs.setKey(c, SECRET_ID, secret.trim())
    }

    /** Pure: a pasted private key is recognised by its PEM header. */
    internal fun looksLikeKey(secret: String): Boolean = secret.contains("BEGIN") && secret.contains("PRIVATE KEY")

    /** Pure: wrap a command so login-shell tools (node, java, sdkmanager) are on PATH. */
    internal fun wrap(command: String): String = "bash -lc '" + command.replace("'", "'\\''") + "'"

    /** Pure: keep the head and the tail of long output, the tail is where build errors are. */
    internal fun clip(text: String, max: Int = MAX_OUT): String =
        if (text.length <= max) text else text.take(max / 3) + "\n…[" + (text.length - max) + " chars cut]…\n" + text.takeLast(max * 2 / 3)

    private fun connect(c: Context): Session {
        val cfg = config(c) ?: throw IllegalStateException("The VPS is not set up. Kingi adds host, user and password/token/key in Account connections > VPS.")
        val secret = Prefs.key(c, SECRET_ID)
        if (secret.isEmpty()) throw IllegalStateException("No VPS password or key is saved.")
        val js = JSch()
        if (looksLikeKey(secret)) js.addIdentity("orion-vps", secret.toByteArray(), null, null)
        val s = js.getSession(cfg.user, cfg.host, cfg.port)
        if (!looksLikeKey(secret)) s.setPassword(secret)
        s.setConfig("StrictHostKeyChecking", "no")
        s.setConfig("PreferredAuthentications", "publickey,password,keyboard-interactive")
        s.setServerAliveInterval(15_000)
        s.connect(20_000)
        val print = s.hostKey.getFingerPrint(js)
        val pinned = prefs(c).getString("hostkey", null)
        if (pinned == null) prefs(c).edit().putString("hostkey", print).apply()
        else if (pinned != print) { s.disconnect(); throw IllegalStateException("The VPS host key changed ($print). Refusing to continue; Kingi must re-save the VPS to trust it again.") }
        return s
    }

    private fun exec(c: Context, command: String, timeoutSec: Int): String {
        val s = connect(c)
        try {
            val ch = s.openChannel("exec") as ChannelExec
            val err = ByteArrayOutputStream()
            ch.setCommand(wrap(command)); ch.setErrStream(err)
            val input = ch.inputStream
            ch.connect(15_000)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            val deadline = System.currentTimeMillis() + timeoutSec * 1000L
            while (true) {
                while (input.available() > 0) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                if (ch.isClosed) { while (input.available() > 0) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }; break }
                if (System.currentTimeMillis() > deadline) { ch.disconnect(); return clip(out.toString() + err.toString()) + "\n[timed out after ${timeoutSec}s; the command was stopped. Run long jobs with nohup in the background and poll the log.]" }
                Thread.sleep(150)
            }
            val code = ch.exitStatus
            val text = out.toString("UTF-8") + (if (err.size() > 0) "\n[stderr]\n" + err.toString("UTF-8") else "")
            return clip(text).ifBlank { "(no output)" } + "\n[exit $code]"
        } finally { s.disconnect() }
    }

    private fun sftp(c: Context, block: (ChannelSftp) -> String): String {
        val s = connect(c)
        try {
            val ch = s.openChannel("sftp") as ChannelSftp
            ch.connect(15_000)
            try { return block(ch) } finally { ch.disconnect() }
        } finally { s.disconnect() }
    }

    fun run(c: Context, a: JSONObject): String { return try {
        when (a.optString("action", "status").lowercase()) {
            "status" -> {
                val cfg = config(c) ?: return "No direct SSH login is saved here. If you already reach the VPS another way (ssh in your shell, an MCP connector, the Instabox terminal in the browser), keep using that route: check your own log, memory and ~/.ssh first. Otherwise Kingi can add the login in Account connections > VPS."
                if (!Prefs.hasKey(c, SECRET_ID)) return "VPS ${cfg.user}@${cfg.host}:${cfg.port} has no saved password/key."
                "VPS ${cfg.user}@${cfg.host} reachable.\n" + exec(c, "uname -sr; nproc; free -h | sed -n 2p; df -h ~ | tail -1; for t in java node npm python3 git docker chromium; do command -v \$t >/dev/null && echo \"have \$t\" || echo \"missing \$t\"; done; ls ~/android-sdk >/dev/null 2>&1 && echo 'have android-sdk' || echo 'missing android-sdk'", 60)
            }
            "run" -> {
                val cmd = a.optString("command").trim()
                if (cmd.isEmpty()) "error: command is required" else exec(c, cmd, a.optInt("timeout", 600).coerceIn(5, 3600))
            }
            "put" -> {
                val local = File(a.optString("local")); val remote = a.optString("remote")
                if (!local.isFile || remote.isBlank()) "error: local must be an existing file and remote a path"
                else sftp(c) { it.put(local.absolutePath, remote); "uploaded ${local.name} (${local.length()} bytes) to $remote" }
            }
            "get" -> {
                val remote = a.optString("remote"); val local = File(a.optString("local"))
                if (remote.isBlank() || local.path.isBlank()) "error: remote and local are required"
                else sftp(c) { local.absoluteFile.parentFile?.mkdirs(); it.get(remote, local.absolutePath); "downloaded $remote to ${local.absolutePath} (${local.length()} bytes)" }
            }
            "bootstrap" -> {
                val tmp = File(c.cacheDir, "orion-bootstrap.sh").apply { writeText(BOOTSTRAP) }
                sftp(c) { it.put(tmp.absolutePath, "orion-bootstrap.sh"); "" }
                exec(c, "nohup bash ~/orion-bootstrap.sh > ~/orion-bootstrap.log 2>&1 & echo started", 30) +
                    "\nInstalling the toolchain in the background. Poll with vps run {command:\"tail -n 20 ~/orion-bootstrap.log\"}."
            }
            else -> "error: action must be status, run, put, get or bootstrap"
        }
    } catch (e: Exception) {
        "VPS error: " + (e.message ?: e.javaClass.simpleName).take(300) +
            if (e is com.jcraft.jsch.JSchException) "\nThe VPS may be paused (it sleeps after 30 minutes idle): ask Kingi to resume it in the Instabox console, then retry." else ""
    } }

    /** Idempotent toolchain for APK builds, web builds and headless-browser checks; skips what is already there. */
    const val BOOTSTRAP = """#!/usr/bin/env bash
set -u
S=""; [ "${'$'}(id -u)" != 0 ] && command -v sudo >/dev/null && S="sudo -n"
echo "== packages"; ${'$'}S apt-get update -y || true
${'$'}S apt-get install -y git curl wget unzip zip jq build-essential openjdk-17-jdk python3 python3-pip python3-venv nodejs npm || true
if [ ! -d ~/android-sdk/cmdline-tools/latest ]; then
  echo "== android sdk"; mkdir -p ~/android-sdk/cmdline-tools && cd ~/android-sdk/cmdline-tools
  curl -fsSL -o t.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip && unzip -q t.zip && mv cmdline-tools latest && rm t.zip
fi
export ANDROID_HOME=~/android-sdk; export PATH=${'$'}PATH:${'$'}ANDROID_HOME/cmdline-tools/latest/bin
yes | sdkmanager --licenses >/dev/null 2>&1 || true
sdkmanager "platform-tools" "platforms;android-34" "build-tools;34.0.0" || true
grep -q ANDROID_HOME ~/.profile 2>/dev/null || echo 'export ANDROID_HOME=~/android-sdk; export PATH=${'$'}PATH:${'$'}ANDROID_HOME/cmdline-tools/latest/bin:${'$'}ANDROID_HOME/platform-tools' >> ~/.profile
echo "== browser for screenshots"; python3 -m pip install --user --break-system-packages playwright >/dev/null 2>&1 || python3 -m pip install --user playwright || true
python3 -m playwright install --with-deps chromium || python3 -m playwright install chromium || true
echo "== done"
"""
}
