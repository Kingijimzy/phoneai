package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionRunTrailTest {
    @Test fun headingsAndTimes() {
        assertEquals("Running 2 commands…  1/2", OrionTrailText.header(2, 1, 1))
        assertEquals("Ran 1 command", OrionTrailText.header(1, 1, 0))
        assertEquals("used 1 min 39 sec", OrionTrailText.used(99_000L))
        assertEquals("picture", OrionFilePreviewKind.of("a/b.PNG"))
        assertEquals("text", OrionFilePreviewKind.of("main.kt"))
    }
}
