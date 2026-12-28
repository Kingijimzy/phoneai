package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionSmokeTest {
    private fun ext(src: String = "RESULT = 1") =
        GeneratedExtension("smoke_demo", "Smoke demo", "python", src, SelfExtendingExtensionPolicy.sha256(src), "demo", 1L, false, false)
    private fun case(n: Int, expect: Any) = JSONObject().put("input", JSONObject().put("n", n)).put("expect", expect)

    private fun sandbox(faithful: Boolean = true, run: (JSONObject) -> JSONObject) = object : ExtensionSandbox {
        override val replaysFaithfully: Boolean get() = faithful
        override fun test(extension: GeneratedExtension, testCases: List<JSONObject>) = ExtensionTestReport(true, extension.sourceSha256, "ok")
        override fun execute(extension: GeneratedExtension, input: JSONObject, grantedCapabilities: Set<String>) = run(input)
    }

    @Test fun theSameAnswersOnTheRealRunPathPass() {
        val r = ExtensionSmoke.run(sandbox { JSONObject().put("ok", true).put("result", it.getInt("n") * 2) }, ext(), listOf(case(2, 4), case(5, 10)))
        assertTrue(r.summary, r.ok)
    }

    @Test fun aDifferentAnswerACrashOrAHangBlocksActivation() {
        assertFalse(ExtensionSmoke.run(sandbox { JSONObject().put("ok", true).put("result", 0) }, ext(), listOf(case(2, 4))).ok)
        assertFalse(ExtensionSmoke.run(sandbox { throw IllegalStateException("boom") }, ext(), listOf(case(2, 4))).ok)
        assertFalse(ExtensionSmoke.run(sandbox { JSONObject().put("ok", false).put("error", "policy") }, ext(), listOf(case(2, 4))).ok)
        val slow = sandbox { Thread.sleep(3_000); JSONObject().put("ok", true).put("result", 4) }
        assertFalse(ExtensionSmoke.run(slow, ext(), listOf(case(2, 4)), timeoutMs = 150L).ok)
    }

    @Test fun sandboxesThatCannotReplayAreSkippedNotFailed() {
        assertTrue(ExtensionSmoke.run(sandbox(faithful = false) { throw IllegalStateException("never called") }, ext(), listOf(case(2, 4))).ok)
    }
}
