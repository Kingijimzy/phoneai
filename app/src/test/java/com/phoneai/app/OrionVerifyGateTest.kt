package com.phoneai.app

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OrionVerifyGateTest {
    @Test fun changedSomethingWithoutLookingGetsSentToLook() {
        assertNotNull(OrionVerifyGate.reason("fix the page", "I fixed the layout and saved the page, it works now.", listOf("workspace_write")))
    }

    @Test fun lookingAfterTheChangeIsEnough() {
        assertNull(OrionVerifyGate.reason("fix the page", "I fixed the layout and saved the page, it works now.", listOf("workspace_write", "show_file")))
        assertNull(OrionVerifyGate.reason("fix the page", "Fixed and saved, the test passes now.", listOf("dev_write", "shell")))
    }

    @Test fun aQuestionAboutNowAnsweredFromMemoryIsChecked() {
        assertNotNull(OrionVerifyGate.reason("what is the latest version?", "The latest version is 4.2 as far as I know right now.", emptyList()))
        assertNull(OrionVerifyGate.reason("what is the latest version?", "The latest version is 4.2 as far as I know right now.", listOf("live_web_search")))
    }

    @Test fun ordinaryChatIsLeftAlone() {
        assertNull(OrionVerifyGate.reason("hey", "Morning Kingi, good to see you again today.", emptyList()))
        assertNull(OrionVerifyGate.reason("do it", "Should I save the file now or later today?", listOf("workspace_write")))
    }
}
