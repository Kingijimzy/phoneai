package com.phoneai.app

/**
 * Attention. His mind is many stores, each with its own block; sent whole they bury the request. This ranks the blocks by how much each
 * bears on THIS request and keeps what fits a fixed budget, so the same size of mind is shown every turn and the relevant part leads.
 */
internal object OrionMindBrief {
    const val BUDGET = 5200
    const val ALWAYS = 100

    data class Block(val name: String, val text: String, val base: Int)

    /** Pure: chosen blocks, in their original order. Blocks with base >= ALWAYS are never dropped. */
    fun fit(blocks: List<Block>, request: String, budget: Int = BUDGET): List<Block> {
        val q = OrionMemoryIndex.tokens(request)
        val live = blocks.filter { it.text.isNotBlank() }
        val scored = live.withIndex().map { (i, b) ->
            val overlap = if (q.isEmpty()) 0 else OrionMemoryIndex.tokens(b.text).intersect(q).size.coerceAtMost(6)
            Triple(i, b, b.base + overlap * 4)
        }
        var used = scored.filter { it.second.base >= ALWAYS }.sumOf { it.second.text.length }
        val chosen = scored.filter { it.second.base >= ALWAYS }.map { it.first }.toMutableSet()
        for ((i, b, _) in scored.filter { it.second.base < ALWAYS }.sortedByDescending { it.third }) {
            if (used + b.text.length <= budget) { chosen += i; used += b.text.length }
        }
        return live.filterIndexed { i, _ -> i in chosen }
    }

    fun render(blocks: List<Block>): String = blocks.joinToString("") { "\n\n" + it.text }
}
