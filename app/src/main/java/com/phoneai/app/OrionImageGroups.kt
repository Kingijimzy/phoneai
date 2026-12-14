package com.phoneai.app

/** Pictures you send one after another with no words are one thing to look at, so they are drawn as a single grid. */
internal object OrionImageGroups {
    fun isPictureOnly(line: OrionChatLine): Boolean = line.kind == "me" && line.imageUri != null && line.text.isBlank()

    fun merge(lines: List<OrionChatLine>): List<OrionChatLine> {
        val out = ArrayList<OrionChatLine>(lines.size)
        for (line in lines) {
            val last = out.lastOrNull()
            if (last != null && isPictureOnly(last) && isPictureOnly(line)) {
                out[out.lastIndex] = last.copy(moreImages = last.moreImages + listOfNotNull(line.imageUri) + line.moreImages)
            } else out.add(line)
        }
        return out
    }
}
