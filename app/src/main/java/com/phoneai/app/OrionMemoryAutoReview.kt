package com.phoneai.app

import android.content.Context

/**
 * Facts Kingi stated himself were extracted from his own messages and then sat "pending" until he tapped Approve, so
 * Orion never used them (a screenshot showed 300 memories with 4 approved). Facts taken from his own words are now
 * approved automatically. Anything Orion wrote about itself, anything sensitive and anything that contradicts an
 * approved memory (setReviewStatus refuses those) still waits for him.
 */
internal object OrionMemoryAutoReview {
    fun eligible(status: String, sensitivity: String, sourceRole: String, confidence: Double): Boolean =
        status == "pending" && sensitivity == "general" && sourceRole == "user_observation" && confidence >= 0.5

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
