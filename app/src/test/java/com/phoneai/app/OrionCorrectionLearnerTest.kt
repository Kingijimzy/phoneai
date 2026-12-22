package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCorrectionLearnerTest {
    @Test fun aComplaintAboutMissedQuestionsBecomesALesson() {
        val lesson = OrionCorrectionLearner.lesson(
            "What is wrong with you why Ans question you keep going and continuing?",
            "create the Witcher 3 port apk tell me how you would achieve it and which file version fits",
            "Here is the build sheet witcher3-poco-f3-buildsheet.html"
        )
        assertNotNull(lesson)
        assertTrue(lesson!!.startsWith(OrionCorrectionLearner.PREFIX))
        assertTrue(lesson.contains("Witcher 3") && lesson.contains("build sheet") && lesson.contains("what is wrong"))
    }

    @Test fun ordinaryMessagesAreNotCorrections() {
        assertFalse(OrionCorrectionLearner.isCorrection("tell me which file version would fit my phone"))
        assertNull(OrionCorrectionLearner.lesson("what is wrong with you", "", "x"))
    }
}
