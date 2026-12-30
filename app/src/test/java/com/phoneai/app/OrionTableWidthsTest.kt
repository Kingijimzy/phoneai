package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionTableWidthsTest {
    @Test fun aNumberColumnStaysNarrow() {
        val w = OrionTableWidths.weights(listOf("#", "Problem"), listOf(listOf("3", "**ArbitrateLock** returned success without writing the thread tag")))
        assertEquals(listOf(3f, 28f), w)
    }
}
