package com.phoneai.app

/** How long the chat waits between redraws of a reply that is still arriving. */
internal object OrionStreamPace {
    fun delayMs(length: Int): Long = (90L + length / 40L).coerceAtMost(400L)
}
