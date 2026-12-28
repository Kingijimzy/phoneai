package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionContextualIntentInterpreterTest {
    @Test fun resolvesContinueAgainstThePriorObjective() {
        val result = OrionContextualIntentInterpreter.resolve(
            "continue",
            listOf("user" to "Audit PhoneAI executors and fix all failing tests."),
            ""
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.CONTINUE_OBJECTIVE, result.kind)
        assertEquals("Audit PhoneAI executors and fix all failing tests.", result.resolvedObjective)
        assertFalse(result.needsClarification)
        assertTrue(result.contextBlock.contains("not an unrelated new command"))
    }

    @Test fun continueTheFirstTaskIsAnExplicitContinuation() {
        val objective = "Research Android AI and save the findings."
        val result = OrionContextualIntentInterpreter.resolve(
            "continue the first task",
            listOf("user" to objective),
            objective
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.CONTINUE_OBJECTIVE, result.kind)
        assertEquals(objective, result.resolvedObjective)
    }

    @Test fun namedContinueResolvesToMatchingActiveObjective() {
        val objective = "Create a task called Orion Reliability Test. Break it into these steps: check memory retrieval, task recovery, provider switching and permission boundaries."
        val result = OrionContextualIntentInterpreter.resolve(
            "Continue the Orion Reliability Test",
            listOf("user" to objective),
            objective
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.CONTINUE_OBJECTIVE, result.kind)
        assertEquals(objective, result.resolvedObjective)
        assertFalse(result.needsClarification)
    }

    @Test fun finishRemainingWorkKeepsTheExistingObjective() {
        val result = OrionContextualIntentInterpreter.resolve(
            "finish the remaining work",
            listOf("user" to "Implement contextual intent understanding in Orion."),
            ""
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.COMPLETE_REMAINING, result.kind)
        assertEquals("Implement contextual intent understanding in Orion.", result.resolvedObjective)
    }

    @Test fun fixThatResolvesToTheActiveTaskRatherThanAKeywordTool() {
        val result = OrionContextualIntentInterpreter.resolve(
            "fix that",
            listOf(
                "user" to "Improve Orion's task recovery.",
                "assistant" to "I found that the resume path drops the latest correction."
            ),
            "Repair Orion's task recovery and preserve its existing behavior."
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.CORRECT_PREVIOUS, result.kind)
        assertTrue(result.contextBlock.contains("Repair Orion's task recovery"))
        assertTrue(result.contextBlock.contains("resume path drops the latest correction"))
        assertTrue(result.contextBlock.contains("not, by themselves, authorization"))
    }
    @Test fun improveTheIntegrationPreservesTheActiveEngineeringObjective() {
        val objective = "Audit PhoneAI executor integration, task recovery and runtime verification."
        val result = OrionContextualIntentInterpreter.resolve(
            "No, improve the integration, not add another feature.",
            listOf("user" to objective, "assistant" to "The audit found disconnected execution paths."),
            objective
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.CORRECT_PREVIOUS, result.kind)
        assertEquals(objective, result.resolvedObjective)
        assertTrue(result.contextBlock.contains("apply the user's correction"))
    }

    @Test fun testEverythingInheritsThePriorSubject() {
        val result = OrionContextualIntentInterpreter.resolve(
            "test everything",
            listOf("user" to "Complete the Telegram delivery verification implementation."),
            ""
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.TEST_OBJECTIVE, result.kind)
        assertEquals("Complete the Telegram delivery verification implementation.", result.resolvedObjective)
    }

    @Test fun unrelatedTopicIsNotDraggedIntoAStaleObjective() {
        // "mission lock": a broadly-worded phrase ("finish the remaining ...") used to re-attach to
        // whatever objective was active even when the message is plainly about something else.
        val objective = "Scan Forex pairs for a valid trade setup."
        val request = "finish the remaining github pr review"
        val result = OrionContextualIntentInterpreter.resolve(request, emptyList(), objective)
        assertEquals(OrionContextualIntentInterpreter.Kind.NEW_OBJECTIVE, result.kind)
        assertEquals(request, result.resolvedObjective)
    }

    @Test fun capabilityWordsInsideAnEngineeringRequestDoNotBecomeToolIntent() {
        val request = "Audit Python, weather, Telegram and GitHub integrations and fix their tests."
        val result = OrionContextualIntentInterpreter.resolve(request, emptyList(), "")
        assertEquals(OrionContextualIntentInterpreter.Kind.NEW_OBJECTIVE, result.kind)
        assertEquals(request, result.resolvedObjective)
        assertTrue(result.contextBlock.contains("do not trigger tools merely because a capability name or keyword appears"))
    }

    @Test fun currentFollowUpInTranscriptDoesNotBecomeItsOwnObjective() {
        val result = OrionContextualIntentInterpreter.resolve(
            "test everything",
            listOf(
                "user" to "Audit all PhoneAI executors and repair failures.",
                "assistant" to "I found dispatch gaps.",
                "user" to "test everything"
            ),
            ""
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.TEST_OBJECTIVE, result.kind)
        assertEquals("Audit all PhoneAI executors and repair failures.", result.resolvedObjective)
    }

    @Test fun whereWereWeReportsTheExistingObjectiveInsteadOfStartingOver() {
        val objective = "Fix Orion provider routing and verify the Android build."
        val result = OrionContextualIntentInterpreter.resolve(
            "Hey, where did we stop?",
            listOf("user" to objective, "assistant" to "The provider routing fix is pushed; build is pending."),
            objective
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.STATUS_CHECK, result.kind)
        assertEquals(objective, result.resolvedObjective)
        assertTrue(result.contextBlock.contains("without restarting the task"))
    }

    @Test fun naturalTryItOnASiteFollowUpResumesThePriorCodingObjective() {
        val objective = "Write a Python scraper, save it in the workspace and test it."
        val result = OrionContextualIntentInterpreter.resolve(
            "Try it on any site to test it if it works",
            listOf("user" to objective, "assistant" to "I created the scraper template."),
            objective
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.TEST_OBJECTIVE, result.kind)
        assertEquals(objective, result.resolvedObjective)
        assertTrue(result.contextBlock.contains("test and verify the existing objective"))
    }

    @Test fun explicitEarlierConversationReferenceIsContextual() {
        val turns = listOf("user" to "We need to repair the keyboard switching crash", "assistant" to "I found the Android 16 settings crash path.")
        val result = OrionContextualIntentInterpreter.resolve("Continue what we discussed last time", emptyList())
        assertEquals(OrionContextualIntentInterpreter.Kind.AMBIGUOUS_REFERENCE, result.kind)
        val recovered = OrionContextualIntentInterpreter.resolve("Continue what we discussed last time", turns)
        assertEquals(OrionContextualIntentInterpreter.Kind.CONTINUE_OBJECTIVE, recovered.kind)
        assertTrue(recovered.resolvedObjective!!.contains("keyboard switching crash"))
    }

    @Test fun explicitHistoricalSearchUsesItsOwnQueryInsteadOfTheLatestObjective() {
        val recent = listOf(
            "user" to "Investigate Telegram message delays and non-replies.",
            "assistant" to "The investigation is still proposal-level."
        )
        val query = "Search our previous conversations for the Orion task where we discussed separating backend executors from dispatchLegacyTool."
        val result = OrionContextualIntentInterpreter.resolve(query, recent, "Investigate Telegram message delays and non-replies.")
        assertEquals(OrionContextualIntentInterpreter.Kind.HISTORICAL_LOOKUP, result.kind)
        assertEquals(query, result.resolvedObjective)
        assertFalse(result.needsClarification)
        assertTrue(result.contextBlock.contains("Do not substitute the most recent task"))
        assertTrue(result.contextBlock.contains("dispatchLegacyTool"))
    }

    @Test fun ambiguousFollowUpDoesNotInventItsTarget() {
        val result = OrionContextualIntentInterpreter.resolve("continue", emptyList(), "")
        assertEquals(OrionContextualIntentInterpreter.Kind.AMBIGUOUS_REFERENCE, result.kind)
        assertTrue(result.needsClarification)
        assertNull(result.resolvedObjective)
    }

    @Test fun standaloneNewRequestRemainsNewEvenWithPriorContext() {
        val result = OrionContextualIntentInterpreter.resolve(
            "What is the weather in Lagos today?",
            listOf("user" to "Audit the PhoneAI repository."),
            ""
        )
        assertEquals(OrionContextualIntentInterpreter.Kind.NEW_OBJECTIVE, result.kind)
        assertEquals("What is the weather in Lagos today?", result.resolvedObjective)
    }
}

class OrionSoftContinueTest {
    @Test fun typoedAndLongerContinuesStillContinue() {
        assertEquals("", OrionContextualIntentInterpreter.softContinueTail("Contune"))
        assertEquals("Use vps heavy work", OrionContextualIntentInterpreter.softContinueTail("Contune Use vps heavy work"))
        assertEquals("the build", OrionContextualIntentInterpreter.softContinueTail("continue, the build"))
        assertNull(OrionContextualIntentInterpreter.softContinueTail("Build me a weather page"))
        assertNull(OrionContextualIntentInterpreter.softContinueTail("contents of the folder please list them now and then some more words here to be long"))
    }
    @Test fun softContinueResolvesToTheActiveObjective() {
        val r = OrionContextualIntentInterpreter.resolve("Contune Use vps heavy work", listOf("user" to "Fix the Witcher port freeze"), "Fix the Witcher port freeze")
        assertEquals(OrionContextualIntentInterpreter.Kind.CONTINUE_OBJECTIVE, r.kind)
        assertEquals("Fix the Witcher port freeze", r.resolvedObjective)
    }
    @Test fun whereWeLeftOffNamesJobStepsAndLastWords() {
        val step = OrionRunLog.Step(1, "shell", "Searched dex strings", "", null, 0L, 5L, OrionRunLog.Status.DONE, "found LARECOMP_VK_TL_HOST")
        val text = OrionWhereWeLeftOff.format("Fix the Witcher port freeze", listOf(step), "Checking the APK for env overrides.", "", listOf("older job" to "done"))
        assertTrue(text.contains("Fix the Witcher port freeze"))
        assertTrue(text.contains("LARECOMP_VK_TL_HOST"))
        assertTrue(text.contains("Checking the APK"))
        assertTrue(text.length <= OrionWhereWeLeftOff.MAX_CHARS)
    }
}
