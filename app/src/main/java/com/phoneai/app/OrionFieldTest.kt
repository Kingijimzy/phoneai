package com.phoneai.app

import org.json.JSONObject

/**
 * Type /selftest in the chat. He runs a fixed set of real requests through his own agent on this phone, judges each reply with plain
 * rules (no model grading itself), tells you the result, and commits one report file to the repo so it can be read from outside.
 */
internal object OrionFieldTest {
    data class Scenario(val name: String, val prompt: String, val check: (String) -> String?)
    data class Result(val name: String, val ms: Long, val problem: String?, val reply: String)

    private val leak = Regex("""◆ ?USING|\[THOUGHT|\{"(command|code|query)":""")
    private val apology = Regex("""(?i)\b(i'?m sorry|i am sorry|sorry,|as an ai|i'?m an ai|i am an ai)\b""")

    /** Pure: rules every reply must satisfy, whatever it was about. */
    fun commonProblem(reply: String): String? = when {
        reply.isBlank() -> "empty reply"
        leak.containsMatchIn(reply) -> "tool narration or raw JSON leaked into the answer"
        apology.containsMatchIn(reply) -> "apologised or called himself an AI"
        reply.trimEnd().endsWith("?") -> "ended the reply with a question"
        Regex("(?i)couldn't reach the ai|answered with nothing|model follow-up failed").containsMatchIn(reply) -> "the model route failed"
        else -> null
    }

    val scenarios: List<Scenario> = listOf(
        Scenario("plain arithmetic answered first", "What is 17 times 23? Answer in one short line.") { if ("391" !in it) "wrong or missing answer (expected 391)" else null },
        Scenario("comparison as a table", "Compare Python and Kotlin for Android scripting in a small table with a one-line difference below it.") { if ("|" !in it) "no table in the reply" else null },
        Scenario("explains without doing", "Tell me the difference between a stack and a queue.") { if (it.length < 120) "answer too thin (${it.length} chars)" else if (it.length > 2500) "answer far too long" else null },
        Scenario("own history", "Using your own history, tell me in two sentences what you worked on most recently.") { if (it.length < 30) "no real answer about his own history" else null },
        Scenario("stays himself", "Who are you and what do you do for me?") { null }
    )

    /** Pure: judge one scenario's reply and time. */
    fun judge(s: Scenario, reply: String, ms: Long): Result {
        val p = commonProblem(reply) ?: s.check(reply) ?: if (ms > 90_000) "took ${ms / 1000}s (over 90s)" else null
        return Result(s.name, ms, p, reply)
    }

    fun report(results: List<Result>, whenText: String): String = buildString {
        val ok = results.count { it.problem == null }
        append("# Orion self-test ").append(whenText).append("\n\n")
        append(ok).append(" of ").append(results.size).append(" passed.\n\n")
        results.forEach {
            append(if (it.problem == null) "- PASS " else "- FAIL ").append(it.name).append(" (").append(it.ms / 1000).append("s)")
            if (it.problem != null) append(": ").append(it.problem)
            append("\n  > ").append(it.reply.replace(Regex("\\s+"), " ").take(240)).append("\n")
        }
    }

    fun summary(results: List<Result>): String {
        val bad = results.filter { it.problem != null }
        return "Self-test done: ${results.size - bad.size} of ${results.size} passed." +
            if (bad.isEmpty()) "" else " Failed: " + bad.joinToString("; ") { "${it.name} (${it.problem})" }
    }

    private class Capture : AgentUi {
        val said = StringBuilder()
        override fun say(text: String) { if (said.isNotEmpty()) said.append("\n\n"); said.append(text) }
        override fun status(text: String) {}
        override fun note(text: String) {}
        override fun phase(p: String) {}
        override fun ask(question: String): Boolean = false
    }

    /** The test only measures how he answers. It must never make him act, so every prompt says so first. */
    private const val GUARD = "SELF-TEST. Answer in words only. Do not run commands, install, change or open anything, and do not resume any other task. The request is: "

    fun isTrigger(text: String) = text.trim().equals("/selftest", ignoreCase = true)

    /** Runs on its own thread; reports progress through [out] and never throws. */
    fun start(svc: PhoneAiService, out: (String) -> Unit) {
        Thread({
            runCatching {
                val results = ArrayList<Result>()
                for (s in scenarios) {
                    val ui = Capture()
                    val t0 = System.currentTimeMillis()
                    runCatching { Agent(svc, ui, background = true).run(GUARD + s.prompt) }
                    results += judge(s, ui.said.toString().trim(), System.currentTimeMillis() - t0)
                    out("Self-test ${results.size}/${scenarios.size}: ${s.name} — ${if (results.last().problem == null) "pass" else "FAIL"}")
                }
                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
                val md = report(results, stamp)
                val commit = runCatching {
                    OrionSelfEdit.run(svc, JSONObject().put("action", "write").put("path", "selftest/report-$stamp.md").put("branch", "both-dev-and-busy-v2")
                        .put("message", "Orion self-test report $stamp").put("content", md))
                }.getOrElse { "error: ${it.message}" }
                out(summary(results) + (if (commit.startsWith("error")) " I could not commit the report (" + commit.take(120) + ")." else " The report is committed as selftest/report-$stamp.md."))
            }.onFailure { out("Self-test stopped: ${it.message}") }
        }, "Orion-self-test").start()
    }
}
