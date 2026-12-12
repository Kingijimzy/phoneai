package com.phoneai.app

import android.content.Context
import java.io.File

/**
 * Background jobs in the Linux guest. A normal command is killed when its reply ends, times out or the owner stops
 * the task; a job is started detached, writes to a log file in the workspace, and keeps running between replies until
 * it finishes or Orion stops it. Handles live in memory (the app process owns the children), logs persist on disk.
 */
internal object LinuxJobs {
    class Job(val id: String, val command: String, val startedAt: Long, val process: Process, val log: File)

    const val MAX_RUNNING = 32
    @Volatile var maxRunning: Int = MAX_RUNNING
    private val jobs = LinkedHashMap<String, Job>()
    private val lock = Any()

    /** Pure: a short id from a counter. */
    fun idFor(n: Int) = "j$n"

    /** Pure: the last [lines] lines of [text], capped so a chatty job cannot flood a reply. */
    fun tail(text: String, lines: Int, maxChars: Int = 6_000): String {
        val all = text.lines()
        val t = all.takeLast(lines.coerceIn(1, 200)).joinToString("\n")
        return if (t.length > maxChars) t.takeLast(maxChars) else t
    }

    private var counter = 0

    fun start(c: Context, command: String): String {
        val cmd = ShellPathMap.forBackend(c, command.trim(), ShellExecutionRouting.Backend.LINUX)
        if (cmd.isEmpty()) return "error: command is required"
        val running = synchronized(lock) { jobs.values.count { it.process.isAlive } }
        if (running >= maxRunning) return "error: $maxRunning jobs are already running; stop one with bg_job stop {id} or wait for it to finish"
        val dir = File(ShellRunner.workspace(c), "jobs").apply { mkdirs() }
        val id = synchronized(lock) { counter += 1; idFor(counter) }
        val log = File(dir, "$id-${System.currentTimeMillis() / 1000}.log")
        val runtime = LinuxRuntimeInstaller(c.applicationContext) { _, _, _ -> }
        val started = runtime.startBackground(
            LinuxRuntimePolicy.productionManifest, cmd, log,
            workspaceHostPath = ShellRunner.workspace(c).absolutePath,
            androidAppDataPath = c.applicationInfo.dataDir,
            sharedStoragePath = File("/storage/emulated/0").takeIf { it.isDirectory }?.absolutePath
        )
        val process = started.getOrElse { return "error: could not start the job: " + (it.message ?: it.javaClass.simpleName).take(200) }
        synchronized(lock) { jobs[id] = Job(id, cmd.take(200), System.currentTimeMillis(), process, log) }
        return "Job $id started in the background and keeps running after this reply. Read it with bg_job log {id:\"$id\"}, stop it with bg_job stop {id:\"$id\"}. Log file: workspace/jobs/${log.name}"
    }

    private fun state(j: Job): String =
        if (j.process.isAlive) "running" else "finished (exit ${runCatching { j.process.exitValue() }.getOrDefault(-1)})"

    fun runningCount(): Int = synchronized(lock) { jobs.values.count { it.process.isAlive } }

    fun list(): String = synchronized(lock) {
        if (jobs.isEmpty()) "No background jobs."
        else jobs.values.joinToString("\n") {
            "- ${it.id} ${state(it)}, ${(System.currentTimeMillis() - it.startedAt) / 60_000} min: ${it.command.take(100)}"
        }
    }

    fun log(id: String, lines: Int): String {
        val j = synchronized(lock) { jobs[id.trim()] } ?: return "error: no job '$id'. Known jobs:\n" + list()
        val text = runCatching { j.log.readText() }.getOrDefault("")
        return "[${j.id} ${state(j)}]\n" + tail(text, lines).ifBlank { "(no output yet)" }
    }

    fun stop(id: String): String {
        val j = synchronized(lock) { jobs[id.trim()] } ?: return "error: no job '$id'"
        if (!j.process.isAlive) return "Job ${j.id} had already finished (${state(j)})"
        j.process.destroy()
        if (!j.process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)) j.process.destroyForcibly()
        return "Job ${j.id} stopped"
    }

    fun run(c: Context, op: String, id: String, command: String, lines: Int): String = when (op.trim().lowercase()) {
        "start", "run" -> start(c, command)
        "log", "tail", "read" -> log(id, lines)
        "stop", "kill" -> stop(id)
        "list", "" -> list()
        else -> "error: bg_job op must be start, list, log or stop"
    }
}
