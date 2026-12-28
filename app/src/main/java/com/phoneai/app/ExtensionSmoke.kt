package com.phoneai.app

import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A new extension passed its test suite through the TEST entry point. The app will call it through the RUN entry
 * point, so before activation the same cases are replayed that way, on a throwaway thread with a time limit:
 * a crash, a hang or a different answer on the real path blocks activation instead of surfacing later in a chat.
 */
internal object ExtensionSmoke {
    data class Result(val ok: Boolean, val summary: String)
    const val MAX_CASES = 3

    /** Pure: the cases worth replaying (object inputs only, because that is what the run path takes). */
    fun cases(testCases: List<JSONObject>): List<JSONObject> =
        testCases.filter { it.opt("input") is JSONObject }.take(MAX_CASES)

    fun run(sandbox: ExtensionSandbox, extension: GeneratedExtension, testCases: List<JSONObject>, timeoutMs: Long = 20_000L): Result {
        val picked = cases(testCases)
        if (!sandbox.replaysFaithfully) return Result(true, "this sandbox cannot replay cases on a separate run path")
        if (picked.isEmpty()) return Result(true, "no object-shaped inputs to replay")
        val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "OrionExtensionSmoke").apply { isDaemon = true } }
        try {
            for ((i, case) in picked.withIndex()) {
                val future = pool.submit(Callable { sandbox.execute(extension, case.getJSONObject("input"), emptySet()) })
                val reply = try {
                    future.get(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (_: java.util.concurrent.TimeoutException) {
                    future.cancel(true)
                    return Result(false, "run ${i + 1} did not finish within ${timeoutMs / 1000}s")
                } catch (e: Exception) {
                    return Result(false, "run ${i + 1} crashed: " + (e.cause ?: e).javaClass.simpleName + " " + ((e.cause ?: e).message ?: "").take(120))
                }
                if (!reply.optBoolean("ok", false)) return Result(false, "run ${i + 1} reported: " + reply.optString("error").ifBlank { "no result" }.take(160))
                if (!RestrictedPythonSandbox.sameJson(reply.opt("result"), case.opt("expect"))) {
                    return Result(false, "run ${i + 1} answered differently on the real run path than in the test")
                }
            }
        } finally {
            pool.shutdownNow()
        }
        return Result(true, "${picked.size} replay${if (picked.size == 1) "" else "s"} matched on the real run path")
    }
}
