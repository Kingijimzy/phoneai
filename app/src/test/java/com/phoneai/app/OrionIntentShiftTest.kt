package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionIntentShiftTest {
    @Test fun freshResumeNewJobAndAskDoneAreTold() {
        assertEquals(OrionIntentShift.Shift.FRESH, OrionIntentShift.classify("start from scratch, create our own apk"))
        assertEquals(OrionIntentShift.Shift.RESUME, OrionIntentShift.classify("continue with the port"))
        assertEquals(OrionIntentShift.Shift.NEW_JOB, OrionIntentShift.classify("build a currency converter"))
        assertEquals(OrionIntentShift.Shift.ASKS_DONE, OrionIntentShift.classify("what did you just do?"))
        assertEquals(OrionIntentShift.Shift.NONE, OrionIntentShift.classify("hello there"))
    }

    @Test fun freshBeatsNewJobAndTheHintsSayWhatToDo() {
        assertTrue(OrionIntentShift.hint("build a new project from scratch").contains("starting fresh"))
        assertTrue(OrionIntentShift.hint("what are you doing now").contains("WHAT I DID LAST"))
    }
}
