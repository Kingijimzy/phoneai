package com.phoneai.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Runs Android app-UID shell commands, Termux commands, and Alpine/PRoot Linux commands. */
object ShellRunner {
    private const val TERMUX_PKG = "com.termux"
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    private const val TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash"
    const val ACTION_RESULT = "com.phoneai.app.TERMUX_RESULT"
    private val ids = AtomicInteger(1000)
    internal class Pending { val latch = CountDownLatch(1); @Volatile var text = "" }
    internal val pending = ConcurrentHashMap<Int, Pending>()

    /** One shared project root for shell, CPython and workspace file tools. */
    fun workspace(c: Context): File {
        return File(c.applicationContext.filesDir, "orion-python/workspace").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun currentDirectory(c: Context): File {
        val defaultDirectory = c.filesDir.canonicalFile
        val saved = c.getSharedPreferences("orion_builtin_shell", Context.MODE_PRIVATE)
            .getString("cwd", defaultDirectory.path) ?: defaultDirectory.path
        val candidate = runCatching { File(saved).canonicalFile }.getOrNull()
        return candidate?.takeIf { it.isDirectory } ?: defaultDirectory
    }

    private fun changeDirectory(c: Context, raw: String): String {
        val defaultDirectory = c.filesDir.canonicalFile
        val current = currentDirectory(c)
        val arg = raw.trim().removeSurrounding("\"").removeSurrounding("'")
        val target = if (arg.isBlank() || arg == "~") defaultDirectory.path else arg
        val candidate = runCatching {
            (if (File(target).isAbsolute) File(target) else File(current, target)).canonicalFile
        }.getOrNull() ?: return "error: invalid directory"
        if (!candidate.isDirectory) return "error: no such directory"
        c.getSharedPreferences("orion_builtin_shell", Context.MODE_PRIVATE).edit().putString("cwd", candidate.path).apply()
        return "cwd: ${candidate.path}"
    }

    /** Resolves a path inside the workspace, refusing anything that escapes it. */
    fun safePath(c: Context, rel: String): File? {
        if (rel.isBlank() || rel.startsWith("/") || rel.contains("\u0000")) return null
        val root = workspace(c).canonicalFile
        val f = File(root, rel).canonicalFile
        return if (f.path == root.path || f.path.startsWith(root.path + File.separator)) f else null
    }

    fun termuxInstalled(c: Context): Boolean = try { c.packageManager.getPackageInfo(TERMUX_PKG, 0); true } catch (_: Exception) { false }

    private fun hasNativeAndroidCommand(name: String): Boolean {
        if (name.isBlank() || name.any { !it.isLetterOrDigit() && it != '_' && it != '-' }) return false
        return listOf("/system/bin/$name", "/system/xbin/$name", "/vendor/bin/$name")
            .any { path -> File(path).let { it.isFile && it.canExecute() } }
    }

    /** Only a lone `cd dir` is a directory change. `cd A 2>/dev/null || cd B; ls` is a shell script and must go to the shell. */
    internal fun isPlainCd(normalized: String): Boolean =
        (normalized == "cd" || normalized.startsWith("cd ")) && !Regex("""[;&|<>`\n]|\$\(""").containsMatchIn(normalized)

    fun runBuiltin(c: Context, command: String, timeoutSec: Long = 20, onOutput: (String) -> Unit = {}): String {
        val normalized = command.trim()
        if (normalized.isEmpty()) return "error: command is required"
        if (normalized.length > LinuxRuntimePolicy.MAX_COMMAND) return "error: command exceeds the ${LinuxRuntimePolicy.MAX_COMMAND} character runtime limit"
        if (isPlainCd(normalized)) {
            return changeDirectory(c, normalized.removePrefix("cd").trim())
        }
        if (normalized == "pwd") {
            return currentDirectory(c).absolutePath
        }
        // Prefer the real Android executable whenever it exists. The JVM convenience
        // implementation is only a fallback for utilities Android does not ship.
        val builtinArgs = BuiltinCommands.parse(normalized)
        val nativeCommand = builtinArgs?.firstOrNull()?.let(::hasNativeAndroidCommand) == true
        if (builtinArgs != null && !nativeCommand) {
            BuiltinCommands.run(c, normalized)?.let { return ShellPolicy.clip(it) }
        }
        return try {
            val p = ProcessBuilder("/system/bin/sh", "-c", normalized).directory(currentDirectory(c)).redirectErrorStream(true).start()
            val out = StringBuffer()
            val reader = Thread { try { p.inputStream.bufferedReader().use { r -> val buf = CharArray(512); while (true) { val n = r.read(buf); if (n < 0) break; val chunk = String(buf, 0, n); synchronized(out) { if (out.length < 20000) out.append(chunk.take(20000 - out.length)) }; runCatching { onOutput(chunk) } } } } catch (_: Exception) { } }
            reader.start()
            val startEpoch = OrionStopSignal.current()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSec.coerceIn(1, 600))
            var exited = p.waitFor(200, TimeUnit.MILLISECONDS)
            while (!exited && System.nanoTime() < deadline && !OrionStopSignal.stoppedSince(startEpoch)) exited = p.waitFor(200, TimeUnit.MILLISECONDS)
            if (!exited && OrionStopSignal.stoppedSince(startEpoch)) { p.destroyForcibly(); reader.join(500); return ShellPolicy.clip(out.toString()) + "\n[stopped by the owner]" }
            if (!exited) { p.destroyForcibly(); reader.join(500); return ShellPolicy.clip(out.toString()) + "\n[timed out after ${timeoutSec}s and was stopped]" }
            reader.join(1000)
            val text = ShellPolicy.clip(out.toString().trimEnd())
            (if (p.exitValue() == 0) "EXIT 0 · SUCCESS\n" else "exit=${p.exitValue()}\n") + text.ifBlank { "(no output)" }
        } catch (e: Exception) { "error: could not run the command (" + (e.message ?: e.javaClass.simpleName).take(120) + ")" }
    }

    fun runTermux(c: Context, command: String, timeoutSec: Long = 60): String {
        val readiness = TermuxBridgeRunner.readiness(c)
        if (readiness != null) {
            return "error: $readiness Open Orion's Termux Bridge settings and complete the listed setup before using where=termux."
        }
        val normalized = command.trim()
        if (normalized.isEmpty()) return "error: command is required"
        if (normalized.length > LinuxRuntimePolicy.MAX_COMMAND) return "error: command exceeds the ${LinuxRuntimePolicy.MAX_COMMAND} character runtime limit"
        val effectiveTimeout = maxOf(timeoutSec, ShellExecutionRouting.commandTimeoutMs(normalized) / 1000L)
            .coerceIn(1L, 1800L)
        val id = ids.incrementAndGet()
        val box = Pending(); pending[id] = box
        return try {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val cb = PendingIntent.getBroadcast(c, id, Intent(c, ShellResultReceiver::class.java).setAction(ACTION_RESULT).putExtra("id", id), flags)
            val termuxTimeout = "/data/data/com.termux/files/usr/bin/timeout"
            val i = Intent("com.termux.RUN_COMMAND").setComponent(ComponentName(TERMUX_PKG, "com.termux.app.RunCommandService"))
                .putExtra("com.termux.RUN_COMMAND_PATH", termuxTimeout)
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("${effectiveTimeout}s", TERMUX_BASH, "-lc", normalized))
                .putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME)
                .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                .putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", cb)
            try { c.startService(i) } catch (_: Exception) { c.startForegroundService(i) }
            if (!box.latch.await(effectiveTimeout + 5L, TimeUnit.SECONDS)) "error: Termux did not answer within ${effectiveTimeout + 5L}s. Check that Termux has allow-external-apps=true and that Orion has the 'Run commands in Termux environment' permission."
            else box.text
        } catch (e: SecurityException) {
            "error: Android refused the Termux call. Grant Orion the permission 'Run commands in Termux environment' (App info > Permissions) and set allow-external-apps=true in ~/.termux/termux.properties."
        } catch (e: Exception) { "error: could not reach Termux (" + (e.message ?: e.javaClass.simpleName).take(120) + ")" }
        finally { pending.remove(id) }
    }

    /** Installs/validates Alpine and prepares a persistent interactive terminal launch. */
    internal fun prepareLinuxTerminalConfig(c: Context): LinuxTerminalLaunchConfig {
        val runtime = LinuxRuntimeInstaller(c.applicationContext)
        val manifest = LinuxRuntimePolicy.productionManifest
        if (!runtime.isReady(manifest)) {
            val installed = runtime.install(manifest)
            check(installed.isSuccess) {
                "Alpine runtime installation failed: ${installed.exceptionOrNull()?.message ?: "unknown error"}"
            }
            check(runtime.isReady(manifest)) { "Alpine runtime did not pass readiness checks after installation." }
        }
        return runtime.interactiveLaunchConfig(
            workspace(c).absolutePath,
            c.applicationInfo.dataDir,
            File("/storage/emulated/0").takeIf { it.isDirectory }?.absolutePath
        )
    }

    fun run(c: Context, command: String, where: String): String =
        runStreaming(c, command, where) { OrionProgress.feed(it) }

    /** Executes a command while forwarding stdout/stderr chunks as they arrive. */
    fun runStreaming(c: Context, rawCommand: String, where: String, onOutput: (String) -> Unit): String {
        // Translate paths into the world the command will run in, so a cd fallback chain does not die on the wrong one.
        val startEpoch = OrionStopSignal.current()
        val command = ShellPathMap.forBackend(c, rawCommand, ShellExecutionRouting.backend(where))
        // Shell risk classification is advisory; it never prevents backend dispatch.
        val normalized = command.trim()
        if (normalized.isEmpty()) return "error: command is required"
        if (normalized.length > LinuxRuntimePolicy.MAX_COMMAND) return "error: command exceeds the ${LinuxRuntimePolicy.MAX_COMMAND} character runtime limit"
        // Buffer complete lines so credentials split across process read chunks are redacted together.
        val pending = StringBuilder()
        val outputLock = Any()
        val safeEmitter: (String) -> Unit = { chunk ->
            val ready = mutableListOf<String>()
            synchronized(outputLock) {
                pending.append(chunk)
                var newline = pending.indexOf("\n")
                while (newline >= 0) {
                    ready += pending.substring(0, newline + 1)
                    pending.delete(0, newline + 1)
                    newline = pending.indexOf("\n")
                }
            }
            ready.forEach { onOutput(AgentPrivacyFilter.safeOutput(it)) }
        }
        val result = when (ShellExecutionRouting.backend(where)) {
            ShellExecutionRouting.Backend.BUILTIN -> runBuiltin(c, command, ShellExecutionRouting.commandTimeoutMs(command) / 1000L, onOutput = safeEmitter)
            ShellExecutionRouting.Backend.ELEVATED -> OrionShizukuBridge.execute(c.applicationContext, "exec", command).also { value -> if (value.isNotBlank()) safeEmitter(value + "\n") }
            ShellExecutionRouting.Backend.TERMUX -> runTermux(c, command).also { value -> if (value.isNotBlank()) safeEmitter(value + "\n") }
            ShellExecutionRouting.Backend.LINUX -> {
                val manifest = LinuxRuntimePolicy.productionManifest
                var lastStage = ""
                var lastProgressBucket = -1L
                val runtime = LinuxRuntimeInstaller(c.applicationContext) { name, current, total ->
                    if (name == "Alpine runtime ready") {
                        if (name != lastStage) {
                            lastStage = name; lastProgressBucket = -1L
                            safeEmitter("[$name]\n")
                        }
                    } else if (total <= 0L) {
                        if (name != lastStage) {
                            lastStage = name; lastProgressBucket = -1L
                            safeEmitter("[$name…]\n")
                        }
                    } else {
                        val percent = (current * 100L / total).coerceIn(0L, 100L)
                        val bucket = percent / 10L
                        if (name != lastStage || bucket != lastProgressBucket) {
                            lastStage = name; lastProgressBucket = bucket
                            safeEmitter("Preparing Alpine: downloading root filesystem $percent%\n")
                        }
                    }
                }
                if (!runtime.isReady(manifest)) {
                    safeEmitter("Preparing built-in Alpine Linux runtime…\n")
                    val installed = runtime.install(manifest)
                    if (installed.isFailure) {
                        "error: Alpine runtime is not ready: ${installed.exceptionOrNull()?.message ?: "installation failed"}. No fallback to Android shell was attempted."
                    } else if (!runtime.isReady(manifest)) {
                        "error: Alpine installation finished but readiness checks failed. No fallback to Android shell was attempted."
                    } else {
                        safeEmitter("Alpine ready. Running command…\n")
                        runtime.execute(manifest, command, ShellExecutionRouting.commandTimeoutMs(command), safeEmitter, workspaceHostPath = workspace(c).absolutePath,
                            androidAppDataPath = c.applicationInfo.dataDir,
                            sharedStoragePath = File("/storage/emulated/0").takeIf { it.isDirectory }?.absolutePath,
                            shouldStop = { OrionStopSignal.stoppedSince(startEpoch) }
                        )
                    }
                } else runtime.execute(
                    manifest, command, ShellExecutionRouting.commandTimeoutMs(command), safeEmitter,
                    workspaceHostPath = workspace(c).absolutePath,
                    androidAppDataPath = c.applicationInfo.dataDir,
                    sharedStoragePath = File("/storage/emulated/0").takeIf { it.isDirectory }?.absolutePath
                )
            }
            ShellExecutionRouting.Backend.UBUNTU -> {
                val m = OrionUbuntu.manifest(c).getOrNull()
                val rt = LinuxRuntimeInstaller(c.applicationContext, LinuxRuntimeInstaller.Flavor.UBUNTU) { name, cur, total ->
                    if (total > 0) safeEmitter("[$name ${cur * 100 / total}%]\n") else safeEmitter("[$name…]\n")
                }
                if (m == null || !rt.isReady(m)) {
                    safeEmitter("Preparing Ubuntu 24.04 runtime…\n")
                    val msg = OrionUbuntu.install(c.applicationContext) { safeEmitter("[$it]\n") }
                    if (msg.startsWith("error:")) msg else {
                        val ready = OrionUbuntu.manifest(c).getOrNull()
                        if (ready == null) "error: Ubuntu manifest unavailable."
                        else rt.execute(ready, command, ShellExecutionRouting.commandTimeoutMs(command), safeEmitter, workspaceHostPath = workspace(c).absolutePath,
                            androidAppDataPath = c.applicationInfo.dataDir,
                            sharedStoragePath = File("/storage/emulated/0").takeIf { it.isDirectory }?.absolutePath)
                    }
                } else rt.execute(m, command, ShellExecutionRouting.commandTimeoutMs(command), safeEmitter, workspaceHostPath = workspace(c).absolutePath,
                    androidAppDataPath = c.applicationInfo.dataDir,
                    sharedStoragePath = File("/storage/emulated/0").takeIf { it.isDirectory }?.absolutePath)
            }
            ShellExecutionRouting.Backend.INVALID -> "error: unknown shell backend. Use where=builtin, linux, ubuntu, termux, or shizuku (the system shell, for anything the app user cannot do)."
        }
        val remainder = synchronized(outputLock) { pending.toString().also { pending.setLength(0) } }
        if (remainder.isNotBlank()) onOutput(AgentPrivacyFilter.safeOutput(remainder))
        // Prefix a local receipt only when the backend exposed a zero exit code.
        // Place it before command output so printed text cannot forge the receipt.
        val verifiedResult = when {
            result.startsWith("EXIT 0 · SUCCESS\n") ->
                result.replaceFirst("EXIT 0 · SUCCESS\n", "EXIT 0 · SUCCESS\nLOCAL VERIFY PASS: shell process exited with code 0.\n")
            result.startsWith("exit=0\n") ->
                result.replaceFirst("exit=0\n", "exit=0\nLOCAL VERIFY PASS: shell process exited with code 0.\n")
            else -> result
        }
        val warning = ShellPolicy.warning(command)
        val elevateHint = if (ShellExecutionRouting.backend(where) == ShellExecutionRouting.Backend.BUILTIN && Regex("permission denied|operation not permitted", RegexOption.IGNORE_CASE).containsMatchIn(verifiedResult))
            "\n[Blocked as the app user. Run it again with where=shizuku: that runs as the system shell.]" else ""
        val reportedResult = (if (warning == null) verifiedResult else warning + verifiedResult) + elevateHint
        AgentPolicy.log(c.applicationContext, "shell:$where", command, null, reportedResult)
        // Dedicated shell command record with secret redaction for independent audit.
        val exitCode = exitCodeFromResult(verifiedResult)
        ShellCommandStore.record(c.applicationContext, ShellExecutionRouting.backend(where).name.lowercase(), command, exitCode, reportedResult, exitCode == 0)
        return reportedResult
    }

    /** Parse only backend-owned exit receipts, never arbitrary command output. */
    internal fun exitCodeFromResult(result: String): Int? = when {
        result.startsWith("EXIT 0 · SUCCESS\n") -> 0
        result.startsWith("exit=") -> result.lineSequence().first()
            .removePrefix("exit=").takeWhile { it == '-' || it.isDigit() }.toIntOrNull()
        result.startsWith("error: EXIT ") -> result.substringAfter("error: EXIT ")
            .takeWhile { it == '-' || it.isDigit() }.toIntOrNull()
        else -> null
    }

    fun writeFile(c: Context, rel: String, content: String): String {
        if (content.toByteArray(Charsets.UTF_8).size > 200_000) return "error: file too large (max 200 KB)"
        val result = OrionPythonWorkspace(c.applicationContext).write(rel, content)
        return if (result.startsWith("saved ")) "wrote ${content.length} chars to shared workspace/$rel" else result
    }

    fun readFile(c: Context, rel: String): String {
        val result = OrionPythonWorkspace(c.applicationContext).read(rel)
        return if (result.startsWith("error:")) result else ShellPolicy.clip(result, 8000)
    }
}

/** Receives Termux's stdout/stderr/exit code for a RUN_COMMAND call. */
class ShellResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        val box = ShellRunner.pending[id] ?: return
        val extras = intent.extras
        val r = intent.getBundleExtra("com.termux.app.extra.PLUGIN_RESULT_BUNDLE")
            ?: intent.getBundleExtra("result")
            ?: extras?.keySet()?.mapNotNull { key -> extras.get(key) as? android.os.Bundle }
                ?.firstOrNull { it.containsKey("stdout") || it.containsKey("exitCode") || it.containsKey("errmsg") }
        box.text = if (r == null) "error: Termux returned no readable result bundle; outcome is unverified."
        else {
            val out = r.getString("stdout").orEmpty()
            val err = r.getString("stderr").orEmpty()
            val code = if (r.containsKey("exitCode")) r.getInt("exitCode") else Int.MIN_VALUE
            val termuxError = r.getInt("err", -1)
            val errmsg = r.getString("errmsg").orEmpty()
            when {
                termuxError != -1 -> "error: TERMUX SERVICE ERROR" + if (errmsg.isBlank()) "" else "\n" + errmsg.take(1000)
                code == Int.MIN_VALUE -> "error: Termux returned output without an exit status; outcome is unverified."
                else -> (if (code == 0) "EXIT 0 · SUCCESS\n" else "error: EXIT $code · FAILED\n") +
                    ShellPolicy.clip((out + (if (err.isNotBlank()) "\nSTDERR\n" + err else "")).trimEnd()).ifBlank { "(no output)" }
            }
        }
        box.latch.countDown()
    }
}
