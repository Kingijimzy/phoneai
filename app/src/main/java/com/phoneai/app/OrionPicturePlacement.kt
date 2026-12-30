package com.phoneai.app

/**
 * Where a restored picture belongs in the conversation. Image bubbles are not saved as messages, so after a chat is
 * reopened the stored copies used to be dumped at the very bottom and followed every new message. A picture is now
 * anchored to the owner message nearest in time to when it was stored, so it sits where it was sent.
 */
internal object OrionPicturePlacement {
    private const val EPOCH_MS_MIN = 1_000_000_000_000L
    private const val EPOCH_MS_MAX = 4_000_000_000_000L
    private const val OLDER_THAN_TIMED_MS = 120_000L

    /** One anchor per picture: the index of the owner line it follows, or -1 when the chat has no owner line. */
    fun anchors(lineIds: List<Long>, lineIsOwner: List<Boolean>, createdAt: List<Long>): List<Int> {
        val owners = lineIsOwner.indices.filter { lineIsOwner[it] }
        if (owners.isEmpty()) return createdAt.map { -1 }
        val timed = owners.filter { lineIds[it] in EPOCH_MS_MIN..EPOCH_MS_MAX }
        val untimed = owners.filter { it !in timed }
        val earliestTimed = timed.minOfOrNull { lineIds[it] }
        return createdAt.map { at ->
            when {
                timed.isEmpty() -> owners.first()
                // A picture older than every message that has a real time belongs to the part of the chat restored without times
                // (its ids are positions). Pinning it to the newest timed message made it follow every new message.
                untimed.isNotEmpty() && earliestTimed != null && at < earliestTimed - OLDER_THAN_TIMED_MS -> untimed.last()
                else -> timed.minByOrNull { kotlin.math.abs(lineIds[it] - at) } ?: owners.first()
            }
        }
    }

    /**
     * A stored picture shows only beside the message it was sent with. Without this, every picture from earlier in a long
     * chat was pinned to whichever message was still on screen, and seemed to follow the conversation around.
     */
    fun sentWithShown(ownerIds: List<Long>, createdAt: List<Long>): List<Boolean> {
        val timed = ownerIds.filter { it in EPOCH_MS_MIN..EPOCH_MS_MAX }
        return createdAt.map { at -> timed.isEmpty() || timed.any { kotlin.math.abs(it - at) <= OLDER_THAN_TIMED_MS } }
    }

    /** Stored pictures that no inline image bubble in this session already shows (same moment, within a minute). */
    fun notInline(inlineLineIds: List<Long>, createdAt: List<Long>): List<Boolean> =
        createdAt.map { at -> inlineLineIds.none { kotlin.math.abs(it - at) <= 60_000L } }
}

/** Message ids that are real, unique, increasing epoch milliseconds, so pictures can be placed by time. */
internal object OrionChatIds {
    private val last = java.util.concurrent.atomic.AtomicLong(0L)
    fun next(): Long {
        while (true) {
            val prev = last.get()
            val n = maxOf(prev + 1, System.currentTimeMillis())
            if (last.compareAndSet(prev, n)) return n
        }
    }
}
