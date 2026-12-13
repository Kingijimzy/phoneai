package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class OrionCompanionTest {
    private fun at(day: Int, hour: Int): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, day, hour, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun stickerTokensBecomeStickersAndLeaveTheText() {
        val (text, stickers) = OrionStickers.split("Done. [sticker:fire] Shipped [sticker:nope]")
        assertEquals("Done.  Shipped".replace("  ", " "), text.replace("  ", " "))
        assertEquals(listOf("🔥"), stickers)
    }

    @Test fun plainTextIsUntouched() = assertEquals("hello" to emptyList<String>(), OrionStickers.split("hello"))

    @Test fun recapRemembersYesterdayAndToday() {
        val now = at(6, 9)
        val owner = listOf(at(5, 20) to "Build the coffee homepage in 3d", at(5, 21) to "Why is gemini voice failing", at(6, 8) to "Morning Orion")
        val text = OrionCompanion.recap(now, owner, emptyList())
        assertTrue(text, text.contains("Yesterday") && text.contains("coffee homepage") && text.contains("Earlier today") && text.contains("Morning Orion"))
    }

    @Test fun emptyHistoryGivesNothingToInvent() = assertEquals("", OrionCompanion.recap(at(6, 9), emptyList(), emptyList()))

    @Test fun machineryMessagesAreNotMemories() {
        val text = OrionCompanion.recap(at(6, 9), listOf(at(5, 20) to "Continue exactly where you left off"), emptyList())
        assertEquals("", text)
    }
}
