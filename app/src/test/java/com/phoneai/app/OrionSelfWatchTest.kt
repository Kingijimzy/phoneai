package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSelfWatchTest {
    private fun e(args: Int, result: String) = OrionSelfWatch.Entry("shell", args, OrionSelfWatch.resultKey(result))

    @Test fun timestampsDoNotHideARepeat() =
        assertEquals(OrionSelfWatch.resultKey("server banner at 10:01"), OrionSelfWatch.resultKey("server banner at 10:02"))

    @Test fun fourDifferentAttemptsSameResultTrips() {
        val h = (1..4).map { e(it, "OSError address in use") }
        assertTrue(OrionSelfWatch.judge(h).contains("SELF-WATCH"))
    }

    @Test fun sameCommandRepeatedIsLeftToTheLoopDetector() {
        val h = (1..4).map { e(1, "OSError address in use") }
        assertEquals("", OrionSelfWatch.judge(h))
    }

    @Test fun progressingResultsAreFine() {
        val h = listOf(e(1, "a"), e(2, "bb"), e(3, "ccc"), e(4, "dddd"))
        assertEquals("", OrionSelfWatch.judge(h))
    }

    @Test fun sixAttemptsEscalate() {
        val h = (1..6).map { e(it, "same failure") }
        assertTrue(OrionSelfWatch.judge(h).contains("Stop it"))
    }

    @Test fun pollingToolsAreIgnored() {
        OrionSelfWatch.reset()
        repeat(8) { assertEquals("", OrionSelfWatch.note("worker_result", "id$it", "running")) }
    }
}
