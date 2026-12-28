package com.phoneai.app

/**
 * Two writers save the same chat: the service writes only what was said (me / ai), and the screen writes everything it shows (also the
 * activity cards, pictures and notes). When the slim writer overwrote the full one, the cards and pictures disappeared after a restart.
 * A slim save now extends what is stored instead of replacing it, so nothing the screen saved is lost; only a real rewrite
 * (a cleared or edited chat) replaces it.
 */
internal object OrionChatMerge {
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }.take(80)
    private fun said(l: OrionChatLine) = l.kind == "me" || l.kind == "ai"
    private fun same(a: OrionChatLine, b: OrionChatLine) = a.kind == b.kind && norm(a.text) == norm(b.text)

    fun mergeSlim(previous: List<OrionChatLine>, incoming: List<OrionChatLine>): List<OrionChatLine> {
        if (previous.isEmpty() || incoming.any { !said(it) }) return incoming
        val prevSaid = previous.filter(::said)
        var k = 0
        while (k < incoming.size && k < prevSaid.size && same(prevSaid[k], incoming[k])) k++
        return when {
            k == prevSaid.size -> previous + incoming.drop(k)   // the stored chat is a prefix: keep everything stored, add what is new
            k == incoming.size -> previous                      // the incoming chat is only an older part of what is stored
            else -> incoming                                    // they diverge: the chat was cleared or rewritten
        }
    }
}
