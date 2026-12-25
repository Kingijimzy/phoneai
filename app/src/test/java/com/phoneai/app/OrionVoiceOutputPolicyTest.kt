package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionVoiceOutputPolicyTest {
    @Test fun readsTheWholeProseAnswerNotJustItsFirstTwoSentences() {
        // The real complaint: a reply was read for a few seconds and then just stopped. Nothing under the
        // ceiling is dropped any more.
        assertEquals(
            "The file is created. I checked that it runs. Here is the complete implementation and explanation.",
            OrionVoiceOutputPolicy.forSpeech("The file is created. I checked that it runs. Here is the complete implementation and explanation.")
        )
    }

    @Test fun anAnswerLongerThanTheCeilingStopsAtASentenceBoundary() {
        val sentence = "This is one complete sentence of a very long answer."
        val long = (1..300).joinToString(" ") { sentence }
        val spoken = OrionVoiceOutputPolicy.forSpeech(long)!!
        assertTrue("spoke ${spoken.length} chars", spoken.length <= OrionVoiceOutputPolicy.SPOKEN_MAX_CHARS)
        assertTrue(spoken.length > OrionVoiceOutputPolicy.SPOKEN_MAX_CHARS - 2 * sentence.length)
        assertTrue(spoken.endsWith(OrionVoiceOutputPolicy.HANDOFF))
        assertTrue("must still stay under the ceiling", spoken.length <= OrionVoiceOutputPolicy.SPOKEN_MAX_CHARS)
    }

    @Test fun anAnswerUnderTheCeilingDoesNotGetAHandoffLine() {
        val spoken = OrionVoiceOutputPolicy.forSpeech("The file is created. I checked that it runs.")!!
        assertFalse("nothing was dropped, so nothing should be announced", spoken.contains(OrionVoiceOutputPolicy.HANDOFF))
    }

    @Test fun fitSentencesKeepsTheFirstEvenWhenItAloneIsOverTheLimit() {
        assertEquals(listOf("A very long first sentence."), OrionVoiceOutputPolicy.fitSentences(listOf("A very long first sentence.", "Next."), 10))
        assertEquals(listOf("One.", "Two."), OrionVoiceOutputPolicy.fitSentences(listOf("One.", "Two.", "Three."), 9))
        assertEquals(listOf("One."), OrionVoiceOutputPolicy.fitSentences(listOf("One.", "Two.", "Three."), 100, maxSentences = 1))
        assertTrue(OrionVoiceOutputPolicy.fitSentences(emptyList(), 100).isEmpty())
    }

    @Test fun aStreamedSentenceDoesNotWaitForItsOwnAudioWhenMoreSpeechIsQueued() {
        // pending counts the job's own last chunk, so 1 means nothing is queued behind it.
        assertTrue(Voice.shouldDrainPlaybackBeforeFinishing(pendingChunks = 1, hasCompletion = false))
        assertFalse(Voice.shouldDrainPlaybackBeforeFinishing(pendingChunks = 2, hasCompletion = false))
        assertFalse(Voice.shouldDrainPlaybackBeforeFinishing(pendingChunks = 5, hasCompletion = false))
        // Something waiting on "done" (resume listening, a chained reply) still gets a real end of speech.
        assertTrue(Voice.shouldDrainPlaybackBeforeFinishing(pendingChunks = 5, hasCompletion = true))
        assertTrue(Voice.shouldDrainPlaybackBeforeFinishing(pendingChunks = 0, hasCompletion = false))
    }

    @Test fun neverReadsCodeFenceAloud() {
        val answer = "I created the calculator and tested it.\n\n```python\ndef add(a, b):\n    return a + b\n```"
        assertEquals("I created the calculator and tested it.", OrionVoiceOutputPolicy.forSpeech(answer))
    }

    @Test fun punctuationInsideCodeCannotLeakIntoSpeech() {
        val answer = """The result is ready. ```python
print("hello.world")
```"""
        assertEquals("The result is ready.", OrionVoiceOutputPolicy.forSpeech(answer))
    }

    @Test fun suppressesCodeOnlyOutput() {
        val answer = "```kotlin\nfun add(a: Int, b: Int) = a + b\n```"
        assertNull(OrionVoiceOutputPolicy.forSpeech(answer))
    }

    @Test fun removesUrlsAndInlineCode() {
        assertEquals(
            "The build passed. I saved the result as a file.",
            OrionVoiceOutputPolicy.forSpeech("The build passed. Run `./gradlew test` and see https://example.com/build. I saved the result as a file.")
        )
    }

    @Test fun progressIsOneShortAcknowledgement() {
        OrionVoiceOutputPolicy.beginTask()
        assertEquals("I'm on it.", OrionVoiceOutputPolicy.progressCue("Running Python, reading output and validating files…"))
        assertNull(OrionVoiceOutputPolicy.progressCue(""))
    }

    @Test fun progressCueIsEmittedOnlyOncePerOwnerTurn() {
        OrionVoiceOutputPolicy.beginTask()
        assertEquals("I'm on it.", OrionVoiceOutputPolicy.progressCue("Starting work"))
        assertNull(OrionVoiceOutputPolicy.progressCue("Still working"))
        OrionVoiceOutputPolicy.beginTask()
        assertEquals("I'm on it.", OrionVoiceOutputPolicy.progressCue("New task"))
    }

    @Test fun voicePersonaSeparatesSpeechFromVisibleTechnicalDetails() {
        val prompt = OrionVoicePersona.INSTRUCTIONS
        assertTrue(prompt.contains("one to three useful sentences"))
        assertTrue(prompt.contains("tool names"))
        assertTrue(prompt.contains("full technical explanation remains in chat"))
        assertFalse(prompt.contains("read every tool"))
    }

    @Test fun recoversOnlyPcmNotDeliveredBySherpaCallback() {
        val generated = floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)
        assertEquals(listOf(0.3f, 0.4f), Voice.pcmNotDeliveredByCallback(generated, 2).toList())
        assertEquals(generated.toList(), Voice.pcmNotDeliveredByCallback(generated, 0).toList())
        assertTrue(Voice.pcmNotDeliveredByCallback(generated, 4).isEmpty())
        assertTrue(Voice.pcmNotDeliveredByCallback(generated, 99).isEmpty())
    }

    @org.junit.Test fun speechCountsAsBehindOnlyPastTheBacklogLimit() {
        assertTrue(!OrionVoiceOutputPolicy.behind(0))
        assertTrue(!OrionVoiceOutputPolicy.behind(OrionVoiceOutputPolicy.MAX_BACKLOG))
        assertTrue(OrionVoiceOutputPolicy.behind(OrionVoiceOutputPolicy.MAX_BACKLOG + 1))
    }
}
