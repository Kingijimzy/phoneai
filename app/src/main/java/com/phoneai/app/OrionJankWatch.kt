package com.phoneai.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Catches the app freezing, with the proof. A light thread asks the main thread to answer every second; if the answer is late it records
 * what the main thread was doing at that moment (the call stack, with the app's own frame picked out). That turns "it hangs sometimes"
 * into a named method, kept in a small log and visible to Orion as a fact about his own body.
 */
internal object OrionJankWatch {
    const val PING_MS = 1000L
    const val STALL_MS = 1500L
    private const val KEEP_BYTES = 40_000
    private val appFrames = listOf("com.phoneai.")

    data class Stall(val atMs: Long, val lateMs: Long, val top: String, val frames: List<String>)

    /** Pure: the app's own frame nearest the top of the stack, which is the culprit worth naming. */
    fun culprit(frames: List<String>): String = frames.firstOrNull { f -> appFrames.any { f.startsWith(it) } } ?: frames.firstOrNull().orEmpty()

    fun frames(trace: Array<StackTraceElement>, limit: Int = 16): List<String> =
        trace.take(limit).map { "${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" }

    fun line(s: Stall): String = "${s.atMs}|${s.lateMs}ms|${s.top}|" + s.frames.take(8).joinToString(" < ")

    fun parse(line: String): Stall? = line.split("|", limit = 4).takeIf { it.size == 4 }?.let {
        Stall(it[0].toLongOrNull() ?: return null, it[1].removeSuffix("ms").toLongOrNull() ?: return null, it[2], it[3].split(" < "))
    }

    private val recent = ArrayDeque<Stall>()
    @Volatile private var started = false

    fun count(sinceMs: Long, now: Long = System.currentTimeMillis()): Int = synchronized(recent) { recent.count { now - it.atMs <= sinceMs } }
    fun worst(sinceMs: Long, now: Long = System.currentTimeMillis()): Stall? = synchronized(recent) { recent.filter { now - it.atMs <= sinceMs }.maxByOrNull { it.lateMs } }

    private fun record(c: Context, s: Stall) {
        synchronized(recent) { recent.addLast(s); while (recent.size > 30) recent.removeFirst() }
        runCatching {
            val f = File(c.filesDir, "orion_jank.log")
            val keep = if (f.exists() && f.length() > KEEP_BYTES) f.readLines().takeLast(60) else emptyList()
            if (keep.isNotEmpty()) f.writeText(keep.joinToString("\n") + "\n")
            f.appendText(line(s) + "\n")
        }
    }

    fun start(c: Context) {
        if (started) return
        started = true
        val app = c.applicationContext
        runCatching { File(app.filesDir, "orion_jank.log").takeIf { it.exists() }?.readLines()?.takeLast(30)?.mapNotNull { parse(it) }?.forEach { synchronized(recent) { recent.addLast(it) } } }
        val main = Handler(Looper.getMainLooper())
        Thread({ watch(app, main, Looper.getMainLooper().thread) }, "Orion-jankwatch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun watch(app: Context, main: Handler, mainThread: Thread) {
        while (true) {
            val answered = java.util.concurrent.atomic.AtomicBoolean(false)
            val sent = SystemClock.elapsedRealtime()
            main.post { answered.set(true) }
            try { Thread.sleep(PING_MS) } catch (_: InterruptedException) { return }
            val woke = SystemClock.elapsedRealtime()
            // If this thread itself overslept (deep sleep, throttling), the lateness is not the main thread's.
            if (answered.get() || woke - sent >= PING_MS + 400) continue
            var trace = mainThread.stackTrace
            var waited = woke - sent
            while (!answered.get() && waited < 20_000) {
                try { Thread.sleep(250) } catch (_: InterruptedException) { return }
                waited = SystemClock.elapsedRealtime() - sent
                if (waited >= STALL_MS && !answered.get()) trace = mainThread.stackTrace
            }
            if (waited >= STALL_MS) {
                val fr = frames(trace)
                record(app, Stall(System.currentTimeMillis(), waited, culprit(fr), fr))
            }
        }
    }
}
