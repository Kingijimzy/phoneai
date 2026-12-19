package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionForemanTest {
    private val list = "Please do these for me today:\n1. Research how the other agent handles loops and write a short report\n2. Fix the battery drain when a script is running in the sandbox\n3. Add a settings page that shows which workers are running right now"

    @Test fun splitsANumberedList() {
        val parts = OrionForeman.split(list)
        assertEquals(3, parts.size)
        assertTrue(parts[1].startsWith("Fix the battery"))
    }

    @Test fun splitsSlashSeparatedAsksThatStartWithATaskVerb() {
        val msg = "Make Orion split work into workers automatically and watch them / Check why the dock freezes while a long shell command runs / Push"
        val parts = OrionForeman.split(msg)
        assertEquals(2, parts.size)
        assertTrue(parts[0].startsWith("Make Orion"))
    }

    @Test fun commentaryIsNotATask() {
        val msg = "I love how Orion talks now and the identity is great / The animation still feels a little slow when the dock opens on my phone / Nothing else"
        assertEquals(emptyList<String>(), OrionForeman.split(msg))
    }

    @Test fun oneAskIsNotSplit() =
        assertEquals(emptyList<String>(), OrionForeman.split("Make Orion look at a screenshot of what he built and fix the layout problems before he reports back to me, please " + "x".repeat(10)))

    @Test fun shortMessagesAreNeverSplit() = assertEquals(emptyList<String>(), OrionForeman.split("1. do a thing now\n2. do another thing"))

    @Test fun aDependentStepStopsTheSplit() {
        val msg = "1. Build the website for the shop in the workspace folder\n2. Then deploy that website to the preview server and check it loads fine\n3. Write the notes"
        assertEquals(emptyList<String>(), OrionForeman.split(msg))
    }

    @Test fun workersNeverSplitAgain() =
        assertEquals(emptyList<String>(), OrionForeman.split("[ORION WORKER \"x\" — spawned] Goal:\n" + list))

    @Test fun partsAreCapped() {
        val many = (1..9).joinToString("\n") { "$it. Research topic number $it and write down what you found about it" }
        assertEquals(OrionForeman.MAX_PARTS, OrionForeman.split(many).size)
    }

    @Test fun aHotPhoneRunsOneWorker() {
        assertEquals(1, OrionForeman.capacityFor(true))
        assertEquals(OrionWorkers.MAX_PARALLEL, OrionForeman.capacityFor(false))
    }

    @Test fun readsTheWorkerIdFromSpawnReply() {
        assertEquals("w1a2b3", OrionForeman.idFrom("Worker w1a2b3 \"part 1\" started in the background (running 1/3)."))
        assertNull(OrionForeman.idFrom("error: 1 worker is already running"))
    }

    @Test fun retryNamesTheFailureAndKeepsTheGoalOnce() {
        val first = OrionForeman.retryObjective("build the page", "error: npm not found")
        assertTrue(first.contains("npm not found")); assertTrue(first.contains("build the page"))
        val again = OrionForeman.retryObjective(first, "error: still failing")
        assertEquals(1, Regex("Goal: build the page").findAll(again).count())
    }

    @Test fun retryOnlyOnceAndNeverForARetry() {
        assertTrue(OrionForeman.shouldRetry(OrionWorkers.State.FAILED, "build the page", false))
        assertFalse(OrionForeman.shouldRetry(OrionWorkers.State.FAILED, "build the page", true))
        assertFalse(OrionForeman.shouldRetry(OrionWorkers.State.DONE, "build the page", false))
        assertFalse(OrionForeman.shouldRetry(OrionWorkers.State.CANCELLED, "build the page", false))
        assertFalse(OrionForeman.shouldRetry(OrionWorkers.State.FAILED, OrionForeman.retryObjective("x y z", "e"), false))
    }

    @Test fun noteTellsTheBrainToWatchNotToDo() {
        val n = OrionForeman.note(listOf("part 1: research", "part 2: fix"), 1, 3)
        assertTrue(n.contains("boss")); assertTrue(n.contains("part 1: research")); assertTrue(n.contains("1 more start by themselves"))
        assertTrue(n.contains("worker_result")); assertTrue(n.contains("Do not do those parts yourself"))
    }

    @Test fun noNoteWhenNothingWasDelegated() = assertEquals("", OrionForeman.note(emptyList(), 0, 3))
}
