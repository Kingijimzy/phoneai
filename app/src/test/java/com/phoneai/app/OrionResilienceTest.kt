package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionResilienceTest {
    @Test fun dohAnswerKeepsOnlyIpv4Records() {
        val json = """{"Status":0,"Answer":[{"name":"a.b","type":5,"data":"x.y."},{"name":"a.b","type":1,"data":"93.184.216.34"},{"name":"a.b","type":28,"data":"2606::1"}]}"""
        assertEquals(listOf("93.184.216.34"), OrionDnsFallback.parseAnswer(json))
        assertTrue(OrionDnsFallback.parseAnswer("not json").isEmpty())
    }

    @Test fun unresolvedHostCountsAsTransient() {
        assertTrue(OrionChatFlood.isTransient("100mdeepsek2: its address could not be resolved from this network (UnknownHostException)."))
    }

    @Test fun bigTextNoteNamesTheFileAndNeverPretendsToBeComplete() {
        val text = "line\n".repeat(5000)
        val note = OrionPaste.fileNote("uploads/pasted-1.txt", text)
        assertTrue(note.contains("uploads/pasted-1.txt"))
        assertTrue(note.contains("COMPLETE text is in uploads/pasted-1.txt"))
        assertTrue(note.length < 3500)
    }
}

class OrionChatBusyAndCodeTest {
    @Test fun busyMatchesWholeStatusWordsOnly() {
        assertTrue(isBusyStatus("Thinking…"))
        assertTrue(isBusyStatus("Running a command"))
        assertTrue(!isBusyStatus("NETWORK READY"))
        assertTrue(!isBusyStatus("Needs your contact"))
        assertTrue(!isBusyStatus("Listening…"))
    }

    @Test fun longCodeIsKeptWhenNothingWasSaved() {
        val code = (1..20).joinToString("\n") { "line$it" }
        val out = OrionChatText.tidyKeep("a\n```kotlin\n$code\n```\nb")
        assertTrue(out.contains("line20"))
        assertTrue(OrionChatText.tidy("a\n```kotlin\n$code\n```\nb").contains("20 lines"))
    }
}
