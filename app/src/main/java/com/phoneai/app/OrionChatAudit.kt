package com.phoneai.app

import android.content.Context
import java.io.File

/**
 * A record of every time the chat screen leaves something out, held back or cuts it, with the reason. "A message vanished" can then be
 * answered from the record instead of guessed: either it was dropped here, for a stated reason, or it never reached the screen.
 */
internal object OrionChatAudit {
    private const val KEEP_BYTES = 30_000

    fun line(reason: String, kind: String, text: String, now: Long = System.currentTimeMillis()): String =
        "$now|$reason|$kind|" + text.replace('\n', ' ').take(80)

    private val recent = ArrayDeque<String>()

    fun note(c: Context, reason: String, kind: String, text: String) {
        val l = line(reason, kind, text)
        synchronized(recent) { recent.addLast(l); while (recent.size > 40) recent.removeFirst() }
        runCatching {
            val f = File(c.filesDir, "orion_chat_audit.log")
            if (f.exists() && f.length() > KEEP_BYTES) f.writeText(f.readLines().takeLast(80).joinToString("\n") + "\n")
            f.appendText(l + "\n")
        }
    }

    fun countSince(ms: Long, now: Long = System.currentTimeMillis()): Int = synchronized(recent) { recent.count { (it.substringBefore('|').toLongOrNull() ?: 0L) >= now - ms } }
}
