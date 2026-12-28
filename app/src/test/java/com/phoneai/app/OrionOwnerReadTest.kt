package com.phoneai.app

import com.phoneai.app.OrionOwnerRead.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionOwnerReadTest {
    @Test fun angryMarksAndStrainWordsRaiseTension() {
        assertTrue(OrionOwnerRead.read("😡 what the issues what can you do stop looping around").tense)
        assertFalse(OrionOwnerRead.read("thanks, that works").tense)
    }

    @Test fun plainQuestionsTasksAndChatAreToldApart() {
        assertEquals(Kind.QUESTION, OrionOwnerRead.read("Just tell what the issues").kind)
        assertEquals(Kind.TASK, OrionOwnerRead.read("build me a weather dashboard").kind)
        assertEquals(Kind.TASK, OrionOwnerRead.read("Can re engineer and fix the port apk ?").kind)
        assertEquals(Kind.CHAT, OrionOwnerRead.read("thanks, that works").kind)
    }

    @Test fun correctionsAreRecognisedFromHowPeopleSayThem() {
        assertEquals(Kind.CORRECTION, OrionOwnerRead.read("I didn't say you should delete any apk").kind)
        assertEquals(Kind.CORRECTION, OrionOwnerRead.read("I said build our own port, not a connector").kind)
    }

    @Test fun askingTheSameThingAgainIsNoticedAndAddsTension() {
        val first = OrionOwnerRead.read("what is the issue with the port")
        val again = OrionOwnerRead.read("tell me what is the issue with the port", listOf("what is the issue with the port"))
        assertFalse(first.repeated)
        assertTrue(again.repeated)
        assertTrue(again.tension > first.tension)
    }

    @Test fun tensionStaysInRange() {
        val r = OrionOwnerRead.read("😡😡😡 STOP STOP STOP AGAIN!!! I TOLD YOU ALREADY!!!")
        assertTrue(r.tension in 0.0..1.0)
        assertTrue(r.tense)
    }
}
