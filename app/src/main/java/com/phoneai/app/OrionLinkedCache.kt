package com.phoneai.app

import android.content.Context

/**
 * Which accounts and apps are connected, read where it is safe to. Each check opens the encrypted key vault, and doing that for
 * every platform on the main thread while the chat redraws is what made the chat stutter and hang as a run added lines. Now it is
 * read on a background thread, the last answer is kept for the screen, and the screen never waits on the vault.
 */
internal object OrionLinkedCache {
    @Volatile private var lastIds: List<String> = emptyList()
    @Volatile private var lastNodes: Set<String> = emptySet()

    fun last(): Pair<List<String>, Set<String>> = lastIds to lastNodes

    /** Blocking: call off the main thread only. */
    fun compute(c: Context): Pair<List<String>, Set<String>> {
        val ids = runCatching { OrionSocialConnector.connectedIds(c) }.getOrDefault(emptyList())
        val nodes = runCatching { OrionWorkspaceApps.connectedNodes(c) }.getOrDefault(emptySet())
        lastIds = ids; lastNodes = nodes
        return ids to nodes
    }
}
