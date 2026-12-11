package com.phoneai.app

import java.net.InetSocketAddress
import java.net.Socket

/**
 * Checks "server running" claims in tool output against reality. A launcher banner proves nothing: PRoot reaps
 * background children when the spawning shell exits, so a server can print its banner and be dead a second later.
 * When a result says something is up on a local port, the app tries the port itself and appends what it found.
 */
internal object OrionClaimCheck {
    private val CLAIM = Regex("(?i)(running|listening|serving|started|ready|live)")
    private val PORT = Regex("(?:127\\.0\\.0\\.1|localhost|0\\.0\\.0\\.0):(\\d{2,5})|(?i:port)\\s+(\\d{2,5})")

    /** Pure: local ports that a result claims are up. */
    fun claimedPorts(result: String): List<Int> = result.lines().asSequence()
        .filter { CLAIM.containsMatchIn(it) }
        .flatMap { line -> PORT.findAll(line).map { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() } }
        .filterNotNull().filter { it in 1024..65535 }.distinct().take(3).toList()

    /** Pure: the line to append given which claimed ports answered. */
    fun verdict(answers: Map<Int, Boolean>): String = answers.entries.joinToString("\n") { (p, up) ->
        if (up) "[CHECKED by the app: port $p answers.]"
        else "[CHECKED by the app: port $p does NOT answer. The process is not running (a banner is not proof; PRoot ends background children when the launching shell exits). Start it with bg_job and check again.]"
    }

    private fun answers(port: Int): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 400); true }
    }.getOrDefault(false)

    fun annotate(result: String): String {
        if (result.length > 20_000) return result
        val ports = claimedPorts(result)
        if (ports.isEmpty()) return result
        return result + "\n" + verdict(ports.associateWith { answers(it) })
    }
}
