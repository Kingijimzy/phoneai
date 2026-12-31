package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrionListBlocksTest {
    @Test fun listItemsStandAlone() {
        val blocks = OrionListBlocks.split("Two things:\n1. first\n  - inside\n\nDone.")
        assertEquals(listOf(null, "1.", "•", null), blocks.map { it.marker })
        assertEquals(1, blocks[2].depth)
    }

    @Test fun onlyCrowdedTablesScroll() {
        assertNull(OrionTableLayout.widths(listOf("Name", "State"), listOf(listOf("Audio", "Not integrated"))))
        assertEquals(listOf(36, 240, 110), OrionTableLayout.widths(listOf("#", "Defect", "Fix"), listOf(listOf("1", "x".repeat(60), "short"))))
    }

    @Test fun removingTheGradeLeavesNoDash() {
        assertEquals("Intro.\n\nthe rest holds.", OrionMetacognition.parse("Intro.\n\n[confidence: 70] — the rest holds.").text)
    }
}
