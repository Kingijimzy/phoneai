package com.phoneai.app

/**
 * Where a restored picture belongs in the conversation. Image bubbles are not saved as messages, so after a chat is
 * reopened the stored copies used to be dumped at the very bottom and followed every new message. A picture is now
 * anchored to the owner message nearest in time to when it was stored, so it sits where it was sent.
 */
internal object OrionPicturePlacement {
    private const val EPOCH_MS_MIN = 1_000_000_000_000L
    private const val EPOCH_MS_MAX = 4_000_000_000_000L

    /** One anchor per picture: the index of the owner line it follows, or -1 when the chat has no owner line. */
    fun anchors(lineIds: List<Long>, lineIsOwner: List<Boolean>, createdAt: List<Long>): List<Int> {
        val owners = lineIsOwner.indices.filter { lineIsOwner[it] }
        if (owners.isEmpty()) return createdAt.map { -1 }
        val timed = owners.filter { lineIds[it] in EPOCH_MS_MIN..EPOCH_MS_MAX }
        return createdAt.map { at ->
            if (timed.isEmpty()) owners.first()
            else timed.minByOrNull { kotlin.math.abs(lineIds[it] - at) } ?: owners.first()
        }
    }
}
