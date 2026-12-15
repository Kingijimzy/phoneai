package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Memory(
    val id: Int, var category: String, var text: String, val created: Long, var updated: Long,
    var pinned: Boolean = false, var sourceRole: String = "agent", var confidence: Double = 0.65,
    var sensitivity: String = "general", var reviewStatus: String = "pending", var evidence: String = ""
)

/** Orion's long-term memory. Saved in a file on the phone, so it survives closing the app. */
object MemoryStore {
    val CATEGORIES = listOf("preference", "routine", "project", "decision", "task", "conversation", "fact")
    private val lock = Any()
    private var cache: MutableList<Memory>? = null

    private fun file(c: Context) = File(c.filesDir, "orion_memory.json")

    fun cat(s: String?): String {
        val v = (s ?: "").lowercase().trim()
        return if (v in CATEGORIES) v else "fact"
    }

    private fun load(c: Context): MutableList<Memory> {
        val existing = cache
        if (existing != null) return existing
        val out = ArrayList<Memory>()
        try {
            val f = file(c)
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    out.add(
                        Memory(
                            o.getInt("id"), cat(o.optString("category", "fact")), o.optString("text", ""),
                            o.optLong("created", 0L), o.optLong("updated", 0L), o.optBoolean("pinned", false),
                            o.optString("sourceRole", "legacy"), o.optDouble("confidence", 0.5),
                            o.optString("sensitivity", "general"), o.optString("reviewStatus", "pending"),
                            o.optString("evidence", "")
                        )
                    )
                }
            }
        } catch (e: Exception) {
        }
        cache = out
        return out
    }

    /** Atomic replacement where supported; return failure instead of silently claiming data was saved. */
    private fun save(c: Context): Boolean {
        val list = cache ?: return false
        val arr = JSONArray()
        for (m in list) {
            arr.put(
                JSONObject().put("id", m.id).put("category", m.category).put("text", m.text)
                     .put("created", m.created).put("updated", m.updated).put("pinned", m.pinned)
                     .put("sourceRole", m.sourceRole).put("confidence", MemoryGovernancePolicy.normalizeConfidence(m.confidence))
                     .put("sensitivity", m.sensitivity).put("reviewStatus", m.reviewStatus)
                     .put("evidence", m.evidence.take(240))
            )
        }
        val target = file(c)
        val temp = File(c.filesDir, "orion_memory.json.tmp")
        return try {
            temp.writeText(arr.toString())
            if (temp.renameTo(target)) {
                true
            } else {
                // Fallback for filesystems where rename-over-existing is unsupported.
                target.writeText(arr.toString())
                temp.delete()
                true
            }
        } catch (_: Exception) {
            temp.delete()
            false
        }
    }

    private fun copyOf(m: Memory) = Memory(
        m.id, m.category, m.text, m.created, m.updated, m.pinned,
        m.sourceRole, m.confidence, m.sensitivity, m.reviewStatus, m.evidence
    )

    fun all(c: Context): List<Memory> = synchronized(lock) { load(c).map { copyOf(it) }.sortedWith(compareByDescending<Memory> { it.pinned }.thenByDescending { it.updated }) }

    /** Model/tool-originated writes remain proposals until the owner reviews them. */
    fun add(c: Context, category: String?, text: String): Memory? =
        addWithProvenance(c, category, text, "agent", 0.65, "pending", "general", "model/tool proposal")

    /** Direct entries typed into the Memory screen are owner-confirmed. */
    fun addOwnerConfirmed(c: Context, category: String?, text: String): Memory? =
        addWithProvenance(c, category, text, "owner", 1.0, "approved", "general", "entered directly by owner")

    /** Explicit self-descriptions are indexed as proposals, never silently approved. */
    fun addObservedProposal(c: Context, category: String?, text: String, confidence: Double, reason: String): Memory? = synchronized(lock) {
        val clean = text.trim().replace("\\n", " ").take(300)
        if (clean.isEmpty() || MemoryGovernancePolicy.sensitivity(clean) == "sensitive") return@synchronized null
        val existing = load(c).firstOrNull { it.text.equals(clean, true) }
        if (existing != null) return@synchronized copyOf(existing)
        addWithProvenance(c, category, clean, "user_observation", confidence, "pending", "general", reason, replaceSimilar = false)
    }

    private fun addWithProvenance(
        c: Context, category: String?, text: String, sourceRole: String, confidence: Double,
        reviewStatus: String, sensitivity: String, evidence: String, replaceSimilar: Boolean = true
    ): Memory? = synchronized(lock) {
        val t = text.trim().replace("\n", " ").take(300)
        if (t.isEmpty()) return@synchronized null
        val list = load(c)
        val now = System.currentTimeMillis()
        val safeSensitivity = MemoryGovernancePolicy.sensitivity(t, sensitivity)
        val dup = list.firstOrNull { it.text.equals(t, true) }
        if (dup != null) {
            // Re-observing an already owner-approved fact must never demote it to a pending
            // agent proposal. Only an explicit owner-originated write may refresh its provenance.
            if (dup.reviewStatus == "approved" && sourceRole != "owner") {
                return@synchronized copyOf(dup)
            }
            val old = copyOf(dup)
            dup.updated = now
            dup.sourceRole = sourceRole
            dup.confidence = MemoryGovernancePolicy.normalizeConfidence(confidence)
            dup.sensitivity = safeSensitivity
            dup.reviewStatus = reviewStatus
            dup.evidence = evidence.take(240)
            if (!save(c)) { restoreFields(dup, old); return@synchronized null }
            runCatching { OrionKnowledgeGraph.forgetMemory(c, dup.id) }
            if (MemoryGovernancePolicy.canUseInPrompt(dup.reviewStatus, dup.sensitivity)) {
                runCatching { OrionKnowledgeGraph.indexMemory(c, dup) }
            }
            return@synchronized copyOf(dup)
        }
        // Unreviewed agent observations cannot replace an owner-approved fact.
        // Only an explicit owner write may consolidate over trusted memory.
        val consolidationCandidates = if (sourceRole == "owner") list else
            list.filter { it.reviewStatus != "approved" && it.reviewStatus != "superseded" }
        val slotConflict = if (replaceSimilar) OrionMemoryConsolidation.conflicting(consolidationCandidates, t, reviewStatus) else null
        val replaced = slotConflict ?: if (replaceSimilar) MemoryRanking.findSuperseded(consolidationCandidates, cat(category), t) else null
        if (replaced != null) {
            val old = copyOf(replaced)
            replaced.text = if (slotConflict != null) OrionMemoryConsolidation.withHistory(old.text, t, now) else t
            replaced.updated = now
            replaced.sourceRole = sourceRole
            replaced.confidence = MemoryGovernancePolicy.normalizeConfidence(confidence)
            replaced.sensitivity = safeSensitivity
            replaced.reviewStatus = reviewStatus
            replaced.evidence = evidence.take(240)
            if (!save(c)) { restoreFields(replaced, old); return@synchronized null }
            if (!OrionMemoryLifecycle.archiveBeforeChange(c, old, "superseded by a newer memory")) {
                restoreFields(replaced, old)
                save(c)
                return@synchronized null
            }
            // Remove superseded terms before indexing the new version under the same memory ID.
            runCatching { OrionKnowledgeGraph.forgetMemory(c, replaced.id) }
            if (MemoryGovernancePolicy.canUseInPrompt(replaced.reviewStatus, replaced.sensitivity)) {
                runCatching { OrionKnowledgeGraph.indexMemory(c, replaced) }
            }
            return@synchronized copyOf(replaced)
        }
        val id = (list.maxOfOrNull { it.id } ?: 0) + 1
        val m = Memory(id, cat(category), t, now, now, false, sourceRole,
            MemoryGovernancePolicy.normalizeConfidence(confidence), safeSensitivity, reviewStatus, evidence.take(240))
        list.add(m)
        val removed = mutableListOf<Memory>()
        while (list.size > 300) removed.add(list.removeAt(0))
        if (!save(c)) {
            list.removeAll { it.id == id }
            list.addAll(0, removed)
            return@synchronized null
        }
        runCatching { OrionKnowledgeGraph.indexMemory(c, m) }
        copyOf(m)
    }

    private fun restoreFields(target: Memory, source: Memory) {
        target.category = source.category
        target.text = source.text
        target.updated = source.updated
        target.pinned = source.pinned
        target.sourceRole = source.sourceRole
        target.confidence = source.confidence
        target.sensitivity = source.sensitivity
        target.reviewStatus = source.reviewStatus
        target.evidence = source.evidence
    }

    fun setReviewStatus(c: Context, id: Int, status: String): Boolean = synchronized(lock) {
        if (status !in setOf("approved", "rejected")) return@synchronized false
        val list = load(c)
        val memory = list.firstOrNull { it.id == id } ?: return@synchronized false
        val oldStatus = memory.reviewStatus
        val oldMemoryText = memory.text
        val approvedOthers = if (status == "approved") list.filter {
            it.id != id && it.reviewStatus == "approved"
        } else emptyList()
        // Subject-slot conflicts (for example, a new home city) must be arbitrated
        // even when the proposal was filed under a different category.
        val slotConflict = if (status == "approved")
            OrionMemoryConsolidation.conflicting(approvedOthers, memory.text, "approved")
        else null
        val superseded = slotConflict ?: if (status == "approved")
            MemoryRanking.findSuperseded(approvedOthers, memory.category, memory.text)
        else null
        val oldSuperseded = superseded?.let { copyOf(it) }
        val oldSupersededUpdated = superseded?.updated
        val oldSupersededEvidence = superseded?.evidence
        memory.reviewStatus = status
        if (slotConflict != null && superseded != null) {
            memory.text = OrionMemoryConsolidation.withHistory(superseded.text, memory.text, System.currentTimeMillis())
        }
        if (superseded != null) {
            superseded.reviewStatus = "superseded"
            superseded.updated = System.currentTimeMillis()
            superseded.evidence = "superseded by approved memory #$id"
        }
        if (!save(c)) {
            memory.reviewStatus = oldStatus
            memory.text = oldMemoryText
            if (superseded != null && oldSuperseded != null) {
                superseded.reviewStatus = oldSuperseded.reviewStatus
                superseded.updated = oldSupersededUpdated ?: oldSuperseded.updated
                superseded.evidence = oldSupersededEvidence.orEmpty()
            }
            return@synchronized false
        }
        if (superseded != null && oldSuperseded != null &&
            !OrionMemoryLifecycle.archiveBeforeChange(c, oldSuperseded, "superseded by owner-approved memory #$id")) {
            memory.reviewStatus = oldStatus
            memory.text = oldMemoryText
            superseded.reviewStatus = oldSuperseded.reviewStatus
            superseded.updated = oldSuperseded.updated
            superseded.evidence = oldSuperseded.evidence
            save(c)
            return@synchronized false
        }
        // Approval/rejection changes graph visibility. Never leave edges from an earlier
        // approved version reachable after the memory becomes pending, rejected or superseded.
        runCatching { OrionKnowledgeGraph.forgetMemory(c, memory.id) }
        if (superseded != null) runCatching { OrionKnowledgeGraph.forgetMemory(c, superseded.id) }
        if (status == "approved") runCatching { OrionKnowledgeGraph.indexMemory(c, memory) }
        true
    }

    fun update(c: Context, id: Int, category: String?, text: String?): Boolean = synchronized(lock) {
        val m = load(c).firstOrNull { it.id == id } ?: return@synchronized false
        val old = copyOf(m)
        if (text != null) {
            val t = text.trim().replace("\\n", " ").take(300)
            if (t.isNotEmpty()) m.text = t
        }
        if (category != null) m.category = cat(category)
        m.updated = System.currentTimeMillis()
        m.sourceRole = "agent"
        m.confidence = 0.65
        m.sensitivity = MemoryGovernancePolicy.sensitivity(m.text)
        m.reviewStatus = "pending"
        m.evidence = "agent/tool update requires owner review"
        if (!save(c)) {
            restoreFields(m, old)
            return@synchronized false
        }
        if (!OrionMemoryLifecycle.archiveBeforeChange(c, old, "memory edited; previous version retained")) {
            restoreFields(m, old)
            save(c)
            return@synchronized false
        }
        runCatching { OrionKnowledgeGraph.forgetMemory(c, id) }
        true
    }

    fun updateOwnerConfirmed(c: Context, id: Int, category: String?, text: String?): Boolean {
        if (!update(c, id, category, text)) return false
        return synchronized(lock) {
            val memory = load(c).firstOrNull { it.id == id } ?: return@synchronized false
            val oldRole = memory.sourceRole
            val oldConfidence = memory.confidence
            val oldStatus = memory.reviewStatus
            val oldEvidence = memory.evidence
            memory.sourceRole = "owner"
            memory.confidence = 1.0
            memory.reviewStatus = "approved"
            memory.evidence = "edited directly by owner"
            if (!save(c)) {
                memory.sourceRole = oldRole
                memory.confidence = oldConfidence
                memory.reviewStatus = oldStatus
                memory.evidence = oldEvidence
                false
            } else {
                runCatching { OrionKnowledgeGraph.indexMemory(c, memory) }
                true
            }
        }
    }

    fun setPinned(c: Context, id: Int, pinned: Boolean): Boolean = synchronized(lock) {
        val memory = load(c).firstOrNull { it.id == id } ?: return@synchronized false
        val previous = memory.pinned
        memory.pinned = pinned
        if (!save(c)) {
            memory.pinned = previous
            return@synchronized false
        }
        true
    }

    fun delete(c: Context, id: Int): Boolean = synchronized(lock) {
        val list = load(c)
        val removed = list.filter { it.id == id }
        if (removed.isEmpty()) return@synchronized false
        list.removeAll { it.id == id }
        if (!save(c)) {
            list.addAll(removed)
            return@synchronized false
        }
        removed.forEach {
            runCatching { OrionKnowledgeGraph.forgetMemory(c, it.id) }
            OrionMemoryLifecycle.clearExpiry(c, it.id)
            OrionMemoryLifecycle.forgetHistory(c, it.id)
            runCatching { OrionRoutineReminderWorker.cancel(c, it.id) }
        }
        true
    }

    fun clear(c: Context): Boolean = synchronized(lock) {
        val list = load(c)
        val previous = list.map { copyOf(it) }
        list.clear()
        if (!save(c)) {
            list.addAll(previous)
            return@synchronized false
        }
        runCatching { OrionKnowledgeGraph.clear(c) }
        previous.forEach {
            OrionMemoryLifecycle.clearExpiry(c, it.id)
            runCatching { OrionRoutineReminderWorker.cancel(c, it.id) }
        }
        OrionMemoryLifecycle.clearHistory(c)
        true
    }

    /** Restore a deleted memory with its original id; refuses to overwrite or duplicate data. */
    fun restore(c: Context, id: Int, category: String, text: String, created: Long, updated: Long, sourceRole: String = "restored", confidence: Double = 0.5, sensitivity: String = "general", reviewStatus: String = "pending", evidence: String = "restored from undo history"): Boolean = synchronized(lock) {
        val clean = text.trim().replace("\n", " ").take(300)
        if (id < 1 || clean.isEmpty()) return@synchronized false
        val list = load(c)
        if (list.any { it.id == id || it.text.equals(clean, true) }) return@synchronized false
        val memory = Memory(id, cat(category), clean, created, updated, false, sourceRole, MemoryGovernancePolicy.normalizeConfidence(confidence), MemoryGovernancePolicy.sensitivity(clean, sensitivity), reviewStatus, evidence.take(240))
        list.add(memory)
        if (!save(c)) {
            list.remove(memory)
            return@synchronized false
        }
        true
    }

    /** Rank relevant memories first, rather than returning the first loose substring match. */
    fun search(c: Context, query: String): List<Memory> {
        val memories = all(c)
        if (MemoryRanking.tokens(query).isEmpty()) return memories.sortedByDescending { it.updated }.take(10)
        val hybrid = MemoryRanking.hybridRank(c, memories, { it.text + " " + it.category }, query, 15)
        if (hybrid.isNotEmpty()) return hybrid
        return memories.map { it to MemoryRanking.score(it, query) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Memory, Int>> { it.second }.thenByDescending { it.first.updated })
            .map { it.first }
    }

    /** Text added to the AI's instructions: pinned and request-relevant memories first, then recent ones. */
    fun promptBlock(c: Context, query: String? = null, limit: Int = 6): String {
        // Filter before ranking: unreviewed pinned proposals must not crowd trusted memories out.
        val approved = all(c).filter {
            MemoryGovernancePolicy.canUseInPrompt(it.reviewStatus, it.sensitivity) &&
                OrionMemoryLifecycle.isActive(c, it.id)
        }
        val boundedLimit = limit.coerceIn(1, 12)
        val pinned = approved.filter { it.pinned }.sortedByDescending { it.updated }
        val lexical = if (query.isNullOrBlank()) emptyList() else
            MemoryRanking.hybridRank(
                c,
                approved.filterNot { it.pinned },
                { it.text + " " + it.category },
                query,
                limit = (boundedLimit * 3).coerceAtMost(30)
            )
        val lexicalIds = lexical.mapTo(hashSetOf()) { it.id }
        val graphIds = if (query.isNullOrBlank()) emptySet() else
            runCatching { OrionKnowledgeGraph.relatedMemoryIds(c, query, limit = 24) }.getOrDefault(emptySet())
        val graphMatches = approved.filter { it.id in graphIds && !it.pinned }
        // Promote graph-only neighbors before ordinary lexical results. Previously graph
        // matches were appended after a 25-item recency-filled list and were almost always
        // truncated by the final prompt limit, so two-hop Cerebro recall rarely reached the model.
        val graphOnly = graphMatches.filterNot { it.id in lexicalIds }
            .sortedWith(compareByDescending<Memory> { it.confidence }.thenByDescending { it.updated })
        val availableSlots = (boundedLimit - pinned.size).coerceAtLeast(0)
        val graphQuota = if (graphOnly.isEmpty() || availableSlots == 0) 0
            else maxOf(1, availableSlots / 3)
        val recent = approved.sortedByDescending { it.updated }
        val items = (pinned + graphOnly.take(graphQuota) + lexical + graphMatches + recent)
            .distinctBy { it.id }
            .take(boundedLimit)
        if (items.isEmpty()) return emptyReason(c)
        return items.joinToString("\n") {
            "[${it.id}] (${it.category}, source=${it.sourceRole}, confidence=${(it.confidence * 100).toInt()}%" +
                (if (it.pinned) ", pinned" else "") + ") " + it.text
        }.ifBlank { emptyReason(c) }
    }

    /**
     * "Nothing to recall" and "three proposals are waiting for your review" are different facts, and the
     * model was being handed the first one for the second situation. It then told the owner it had no
     * memory of things it had in fact written down, which reads as amnesia rather than governance.
     * The pending text is never quoted here — only counted, and only so the model can ask the owner.
     */
    private fun emptyReason(c: Context): String {
        val waiting = all(c).count {
            it.reviewStatus == "pending" && it.sensitivity == "general" &&
                OrionMemoryLifecycle.isActive(c, it.id)
        }
        if (waiting > 0) return "(nothing owner-approved to recall yet, but $waiting " +
            "learning proposal${if (waiting == 1) "" else "s"} from earlier sessions " +
            "${if (waiting == 1) "is" else "are"} waiting for your review in the Memory screen. " +
            "They become recallable once approved; do not state them as facts before that.)"
        return "(no stored memories yet)"
    }
}
