package com.phoneai.app

import android.content.Context

/**
 * Memories sat "pending" until Kingi tapped Approve, so Orion never used them and the knowledge graph stayed empty (a
 * screenshot showed 300 memories with 4 approved). Memory is Orion's own notebook, so everything ordinary is approved
 * automatically, whether Kingi said it or Orion noted it. Anything sensitive and anything that contradicts an approved
 * memory (setReviewStatus refuses those) still waits for him.
 */
internal object OrionMemoryAutoReview {
    fun eligible(status: String, sensitivity: String, sourceRole: String, confidence: Double): Boolean =
        status == "pending" && sensitivity == "general" && sourceRole.isNotBlank() && confidence >= 0.4

    @Synchronized fun sweep(c: Context): Int {
        var approved = 0
        runCatching {
            MemoryStore.all(c).filter { eligible(it.reviewStatus, it.sensitivity, it.sourceRole, it.confidence) }.forEach { m ->
                if (runCatching { MemoryStore.setReviewStatus(c, m.id, "approved") }.getOrDefault(false)) approved++
            }
        }
        if (approved > 0) OrionDecisions.say("memory", "kept $approved thing${if (approved == 1) "" else "s"} Kingi told me")
        return approved
    }
}
