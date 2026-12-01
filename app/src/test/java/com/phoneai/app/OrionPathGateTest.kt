package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionPathGateTest {
    private val reply = "Files delivered to /sdcard/Download/Orion/car-site/ and /sdcard/Download/Orion/car-site/index.html."

    @Test fun flagsPathsThatAreNotOnDiskWhenSomethingWasWritten() {
        val m = OrionPathGate.missing(reply, setOf("dev_write")) { it.endsWith("index.html") }
        assertEquals(listOf("/sdcard/Download/Orion/car-site"), m)
        assertTrue(OrionPathGate.annotate(reply, setOf("save_file")) { false }.contains("not on disk"))
    }

    @Test fun silentWhenNothingWasWrittenOrEverythingExists() {
        assertTrue(OrionPathGate.missing(reply, setOf("live_web_search")) { false }.isEmpty())
        assertEquals(reply, OrionPathGate.annotate(reply, setOf("dev_write")) { true })
    }
}
