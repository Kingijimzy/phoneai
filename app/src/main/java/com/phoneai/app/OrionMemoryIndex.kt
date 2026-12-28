package com.phoneai.app

import android.content.Context

/**
 * One index over every separate store (beliefs, notes about Kingi, follow-ups, lessons, journal, guesses, story), so a
 * fact in one store finds the related fact in another: "the build fails on the same file you complained about last week".
 * Relevance, not topic-matching only: a hit scores by shared meaningful words, a bonus when the words also appear in a
 * different store, and a small recency lift. Read-only; it never changes any store.
 */
internal object OrionMemoryIndex {
    data class Doc(val source: String, val text: String, val at: Long)
    data class Hit(val doc: Doc, val score: Double)

    private val stop = setOf("that", "this", "with", "from", "have", "your", "what", "when", "will", "would", "could", "should", "about", "there", "their", "then", "than", "them", "into", "just", "like", "make", "does", "dont", "didnt", "cant", "were", "been", "being", "also", "only", "some", "more", "very", "much")

    fun tokens(s: String): Set<String> =
        Regex("[a-z0-9_.]{4,}").findAll(s.lowercase()).map { it.value.trim('.', '_') }.filter { it.length >= 4 && it !in stop }.toSet()

    fun collect(c: Context): List<Doc> = buildList {
        runCatching { OrionBeliefs.all(c).forEach { add(Doc("belief/" + it.scope, it.text + " " + it.evidence.joinToString(" "), it.updatedAt)) } }
        runCatching { OrionRelationshipMemory.all(c).forEach { add(Doc("note", it.subject + " " + it.detail, it.at)) } }
        runCatching { OrionFollowUpStore.pending(c).forEach { add(Doc("open loop", it.text, it.createdAt)) } }
        runCatching { OrionLessons.all(c).forEach { add(Doc("lesson", it, 0L)) } }
        runCatching { OrionJournal.recent(c, 40).forEach { add(Doc("journal", it.goal + " " + it.outcome + " " + it.lesson, it.at)) } }
        runCatching { OrionPredictions.all(c).forEach { add(Doc("guess", it.claim + " " + it.note, it.madeAt)) } }
        runCatching { OrionWatcherMemory.all(c).forEach { add(Doc("watcher/" + it.kind, it.text, it.at)) } }
        runCatching { OrionStory.recent(c, 14).forEach { add(Doc("story", it.second, it.first)) } }
    }

    /** Pure: ranks docs for a query. */
    fun rank(docs: List<Doc>, query: String, now: Long, limit: Int = 5): List<Hit> {
        val q = tokens(query)
        if (q.isEmpty()) return emptyList()
        val hits = docs.mapNotNull { d ->
            val shared = tokens(d.text).intersect(q)
            if (shared.isEmpty()) null else Triple(d, shared, shared.size.toDouble())
        }
        // A word that shows up in two or more different stores is a join point: lift every doc that carries it.
        val storeCount = hits.flatMap { (d, sh, _) -> sh.map { it to d.source.substringBefore('/') } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet().size }
        return hits.map { (d, sh, base) ->
            val join = sh.count { (storeCount[it] ?: 1) >= 2 } * 1.5
            val ageDays = if (d.at <= 0L) 30.0 else ((now - d.at) / 86_400_000.0).coerceIn(0.0, 60.0)
            Hit(d, base * 2 + join + (1.0 - ageDays / 60.0))
        }.sortedByDescending { it.score }.take(limit)
    }

    fun recall(c: Context, query: String, limit: Int = 5, now: Long = System.currentTimeMillis()): String =
        rank(collect(c), query, now, limit).joinToString("\n") { "[${it.doc.source}] ${it.doc.text.trim().replace("\n", " ").take(160)}" }.ifBlank { "nothing related in memory" }

    /** Only shows when the hits span at least two stores: that is the part a single-store recall cannot give. */
    fun promptBlock(c: Context, query: String): String = runCatching {
        val hits = rank(collect(c), query, System.currentTimeMillis(), 4)
        if (hits.map { it.doc.source.substringBefore('/') }.toSet().size < 2) return@runCatching ""
        "RELATED ACROSS MY MEMORY (join these facts when they matter): " + hits.joinToString(" | ") { "[${it.doc.source}] ${it.doc.text.trim().replace("\n", " ").take(110)}" }
    }.getOrDefault("")
}
