package com.phoneai.app

/**
 * Decides whether a delete command reaches something that belongs to Kingi (his phone's files,
 * other apps' data, the device itself). Deleting Orion's own workspace, temp and relative paths is
 * Orion's own business and never needs a question.
 */
internal object OrionDeleteScope {
    private val orionOwn = Regex("""/(?:sdcard|storage/emulated/0)/Orion[A-Za-z0-9._-]*""", RegexOption.IGNORE_CASE)
    private val userData = Regex(
        """(?i)(?:/sdcard\b|/storage/|/mnt/(?:sdcard|media|user|runtime)|/data/media\b|/data/data/(?!com\.phoneai\.app)|/data/user/\d+/(?!com\.phoneai\.app)|\bDCIM\b|\bWhatsApp\b|\bDownloads?\b/)"""
    )
    private val catastrophic = Regex(
        """(?is)\b(?:mkfs(?:\.[a-z0-9]+)?|wipefs|blkdiscard)\b|\bfastboot\s+(?:erase|format)\b|\brecovery\s+--wipe\b|\bdd\b[^;&|]*\bof\s*=\s*/dev/|(?:>|>>)\s*/dev/(?:block|mmcblk|sd[a-z])|\brm\s+(?:-[a-zA-Z]+\s+)+(?:/|/\*|~|~/|\${'$'}HOME/?|/data|/system)(?:\s|$|;|&|\|)"""
    )

    fun reachesUserData(text: String): Boolean {
        val scrubbed = orionOwn.replace(text, " ")
        return catastrophic.containsMatchIn(scrubbed) || userData.containsMatchIn(scrubbed)
    }
}
