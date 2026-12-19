package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit owner grants for contextual signals. A grant is a scope, not blanket permission
 * to inspect the phone. Android runtime permissions and OS service state remain mandatory.
 */
internal enum class OrionSensorScope {
    MOTION, DEVICE_STATE, LOCATION, SCREEN_CONTEXT, MICROPHONE, NOTIFICATIONS, APP_USAGE, CHRONOS_AWARENESS, ROUTINE_REMINDERS, CONTACTS, NETWORK, CALENDAR_EVENTS
}

internal data class OrionSensorGrant(
    val scope: OrionSensorScope,
    val enabled: Boolean,
    val grantedAt: Long,
    val expiresAt: Long,
    val foregroundOnly: Boolean = true
) {
    fun active(now: Long = System.currentTimeMillis()): Boolean =
        enabled && (expiresAt == 0L || expiresAt > now)
}

internal object OrionSensorConsent {
    private const val PREFS = "orion_sensor_consent_v1"

    fun grant(
        context: Context,
        scope: OrionSensorScope,
        durationMs: Long,
        foregroundOnly: Boolean = true
    ): OrionSensorGrant {
        val now = System.currentTimeMillis()
        val expiry = if (durationMs <= 0L) 0L else now + durationMs.coerceAtMost(365L * 24 * 60 * 60 * 1000)
        val value = OrionSensorGrant(scope, true, now, expiry, foregroundOnly)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("${scope.name}_enabled", true)
            .putLong("${scope.name}_granted_at", now)
            .putLong("${scope.name}_expires_at", expiry)
            .putBoolean("${scope.name}_foreground_only", foregroundOnly)
            .apply()
        return value
    }

    fun revoke(context: Context, scope: OrionSensorScope) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("${scope.name}_enabled", false).apply()
    }

    fun read(context: Context, scope: OrionSensorScope, now: Long = System.currentTimeMillis()): OrionSensorGrant {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val grant = OrionSensorGrant(
            scope, p.getBoolean("${scope.name}_enabled", false),
            p.getLong("${scope.name}_granted_at", 0L),
            p.getLong("${scope.name}_expires_at", 0L),
            p.getBoolean("${scope.name}_foreground_only", true)
        )
        if (grant.enabled && !grant.active(now)) revoke(context, scope)
        return grant.copy(enabled = grant.active(now))
    }

    fun activeScopes(context: Context): Set<OrionSensorScope> =
        OrionSensorScope.values().filterTo(linkedSetOf()) { read(context, it).active() }
}

/** Routine suggestions are derived only from owner-approved routine memories. */
internal data class OrionRoutineSuggestion(
    val memoryId: Int,
    val title: String,
    val confidence: Double,
    val suggestedAt: Long,
    val dismissedUntil: Long = 0L
)

internal object OrionRoutinePolicy {
    fun eligible(context: Context, memory: Memory, now: Long = System.currentTimeMillis()): Boolean =
        memory.category == "routine" &&
            MemoryGovernancePolicy.canUseInPrompt(memory.reviewStatus, memory.sensitivity) &&
            MemoryGovernancePolicy.normalizeConfidence(memory.confidence) >= 0.75 &&
            OrionMemoryLifecycle.isActive(context, memory.id, now)

    fun suggestions(context: Context, memories: List<Memory>, now: Long = System.currentTimeMillis()): List<OrionRoutineSuggestion> =
        memories.filter { eligible(context, it, now) }
            .sortedWith(compareByDescending<Memory> { it.confidence }.thenByDescending { it.updated })
            .take(8)
            .map { OrionRoutineSuggestion(it.id, it.text, it.confidence, now) }

    fun promptBlock(context: Context, memories: List<Memory>): String {
        val items = suggestions(context, memories).take(5)
        if (items.isEmpty()) return ""
        return buildString {
            appendLine("OWNER-APPROVED ROUTINE SUGGESTIONS (use only when relevant; do not nag or assume a schedule)")
            items.forEach { item ->
                appendLine("- routine_id=${item.memoryId}; confidence=${(item.confidence * 100).toInt()}%; ${item.title}")
            }
            appendLine("You may suggest a useful reminder when context makes it timely. Never schedule or repeat a reminder without an explicit owner-selected time, recurrence and active ROUTINE_REMINDERS grant.")
        }
    }
}

/** Conservative model limits. Unknown models get a small safe budget rather than an invented large one. */
internal data class OrionModelCapabilities(
    val contextTokens: Int,
    val maxOutputTokens: Int,
    val vision: Boolean,
    val audioInput: Boolean,
    val audioOutput: Boolean,
    val videoInput: Boolean
)

internal object OrionProviderContextPolicy {
    fun capabilities(providerId: String, modelId: String, transport: String = "chat"): OrionModelCapabilities {
        val p = providerId.lowercase()
        val m = modelId.lowercase()
        val isGeminiLive = transport == "gemini_live" && p == "gemini" && m.contains("live")
        // These flags describe the selected request route, not broad model-family marketing.
        // Chat-completions routes support images only for known multimodal families. Audio/video
        // are exposed only on the dedicated Gemini Live transport.
        val vision = transport == "chat" && (
            (p == "gemini" && m.startsWith("gemini-")) ||
            m.startsWith("claude-") ||
            m.contains("gpt-4o") || m.contains("gpt-4.1") ||
            m.contains("llama-4") || m.contains("gemma-3") ||
            m.contains("vision") || m.contains("pixtral") || m.contains("llava") || m.contains("-vl") ||
            m.contains("vila") || m.contains("paligemma") ||
            m.contains("nemotron-3.5-super-vl") || m.contains("qwen2.5-vl") ||
            m.contains("qwen-vl")
        )
        val context = when {
            m.contains("gemini-2.5") || m.contains("gemini-3") ||
                m.contains("gemini-flash-latest") || m.contains("gemini-flash-lite-latest") -> 1_000_000
            m.startsWith("claude-") -> 200_000
            m.contains("gpt-4.1") -> 1_047_576
            m.contains("gpt-4o") -> 128_000
            m.contains("llama-4") -> 128_000
            m.contains("nemotron-3.5") -> 128_000
            m.contains("deepseek-v3") -> 64_000
            m.contains("llama-3.3") -> 128_000
            p == "local" -> 8_192
            else -> 131_072
        }
        val output = when {
            p == "local" -> 2_048
            m.contains("gemini") || m.startsWith("claude-") -> 32_768
            m.contains("gpt-4.1") || m.contains("gpt-4o") -> 16_384
            else -> 32_768
        }
        val known = OrionModelLimits.resolve(providerId, modelId)
        return OrionModelCapabilities(
            known?.context ?: context, known?.output ?: output, vision,
            audioInput = isGeminiLive,
            audioOutput = isGeminiLive,
            videoInput = false
        )
    }

    fun inputBudget(capabilities: OrionModelCapabilities, requestedOutput: Int): Int =
        (capabilities.contextTokens - requestedOutput.coerceIn(256, capabilities.maxOutputTokens) - 1_024)
            .coerceAtLeast(1_024)

    fun newestUserImageCount(messages: JSONArray): Int {
        val newestUser = (messages.length() - 1 downTo 0)
            .asSequence().mapNotNull { messages.optJSONObject(it) }
            .firstOrNull { it.optString("role") == "user" } ?: return 0
        val content = newestUser.opt("content") as? JSONArray ?: return 0
        return (0 until content.length()).count { index ->
            val type = content.optJSONObject(index)?.optString("type")
            type == "image_url" || type == "input_image"
        }
    }

    private fun messageCost(item: JSONObject): Int {
        val content = item.opt("content")
        val tokens = when (content) {
            is String -> ContextWindowBudget.estimateTokens(content)
            is JSONArray -> {
                var total = 0
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i)
                    if (part == null) {
                        total += ContextWindowBudget.estimateTokens(content.opt(i).toString())
                    } else when (part.optString("type")) {
                        "text" -> total += ContextWindowBudget.estimateTokens(part.optString("text"))
                        "image_url", "input_image" -> total += 1_024
                        else -> total += ContextWindowBudget.estimateTokens(part.toString())
                    }
                }
                total
            }
            else -> ContextWindowBudget.estimateTokens(content?.toString().orEmpty())
        }
        return tokens + 12
    }

    /** Head plus tail: identity sits at the start and tool/result rules at the end, so a small model keeps both. */
    internal fun headAndTail(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val mark = "\n[...middle trimmed to fit this model's context...]\n"
        val room = (maxChars - mark.length).coerceAtLeast(0)
        val head = room * 55 / 100
        return text.take(head) + mark + text.takeLast(room - head)
    }

    private fun clipped(item: JSONObject, maxTokens: Int): JSONObject {
        val copy = JSONObject(item.toString())
        val content = copy.opt("content")
        val maxChars = maxTokens.coerceAtLeast(1) * 4
        when (content) {
            is String -> copy.put("content", if (item.optString("role") in setOf("system", "developer")) headAndTail(content, maxChars) else content.take(maxChars))
            is JSONArray -> {
                val out = JSONArray()
                var remaining = maxTokens
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i)
                    if (part == null) continue
                    when (part.optString("type")) {
                        "text" -> {
                            if (remaining <= 0) continue
                            val text = part.optString("text")
                            val keep = minOf(text.length, remaining * 4)
                            out.put(JSONObject(part.toString()).put("text", text.take(keep)))
                            remaining -= ContextWindowBudget.estimateTokens(text.take(keep))
                        }
                        "image_url", "input_image" -> {
                            if (remaining >= 1_024) {
                                out.put(JSONObject(part.toString()))
                                remaining -= 1_024
                            }
                        }
                        else -> if (remaining > 0) {
                            out.put(JSONObject(part.toString()))
                            remaining -= ContextWindowBudget.estimateTokens(part.toString())
                        }
                    }
                }
                copy.put("content", out)
            }
        }
        return copy
    }

    /** Keep the complete instruction prefix where possible and always preserve the newest user turn. */
    fun fitMessages(
        messages: JSONArray,
        capabilities: OrionModelCapabilities,
        requestedOutput: Int
    ): JSONArray {
        val budget = inputBudget(capabilities, requestedOutput)
        val system = mutableListOf<JSONObject>()
        val conversation = mutableListOf<JSONObject>()
        for (i in 0 until messages.length()) {
            val item = messages.optJSONObject(i)?.let { JSONObject(it.toString()) } ?: continue
            if (item.optString("role") in setOf("system", "developer")) system.add(item)
            else conversation.add(item)
        }

        // Tool-call exchanges are indivisible context units. Never send an assistant tool_calls
        // envelope without every matching tool result, and never retain orphan tool results.
        val groups = mutableListOf<List<JSONObject>>()
        var index = 0
        while (index < conversation.size) {
            val item = conversation[index]
            val role = item.optString("role")
            val calls = item.optJSONArray("tool_calls")
            if (role == "assistant" && calls != null && calls.length() > 0) {
                val expected = (0 until calls.length()).mapNotNull { callIndex ->
                    calls.optJSONObject(callIndex)?.optString("id")?.takeIf { it.isNotBlank() }
                }.toSet()
                val results = mutableListOf<JSONObject>()
                val found = linkedSetOf<String>()
                var cursor = index + 1
                while (cursor < conversation.size && found.size < expected.size) {
                    val candidate = conversation[cursor]
                    if (candidate.optString("role") != "tool") break
                    val callId = candidate.optString("tool_call_id")
                    if (callId !in expected || !found.add(callId)) break
                    results.add(candidate)
                    cursor++
                }
                if (expected.isNotEmpty() && found == expected) {
                    groups.add(listOf(item) + results)
                    index = cursor
                } else {
                    // Incomplete history is unsafe as a provider transcript. Drop the whole
                    // incomplete exchange; later independent user/assistant turns can survive.
                    index = maxOf(index + 1, cursor)
                    while (index < conversation.size && conversation[index].optString("role") == "tool") index++
                }
                continue
            }
            if (role != "tool") groups.add(listOf(item))
            index++
        }

        val selected = mutableListOf<JSONObject>()
        var used = 0
        var systemRemaining = (budget * 45 / 100).coerceAtLeast(512)
        system.forEach { item ->
            if (systemRemaining <= 0) return@forEach
            val cost = messageCost(item)
            val keep = if (cost <= systemRemaining) item else clipped(item, systemRemaining - 12)
            val keptCost = messageCost(keep)
            if (keptCost <= systemRemaining && keptCost > 0) {
                selected.add(keep)
                used += keptCost
                systemRemaining -= keptCost
            }
        }

        var remaining = (budget - used).coerceAtLeast(1)
        val newestUserGroup = groups.indexOfLast { group -> group.any { it.optString("role") == "user" } }
        val retained = mutableListOf<Pair<Int, List<JSONObject>>>()
        for (groupIndex in groups.indices.reversed()) {
            val group = groups[groupIndex]
            val cost = group.sumOf(::messageCost)
            if (cost <= remaining) {
                retained.add(groupIndex to group)
                remaining -= cost
            } else if (groupIndex == newestUserGroup && group.size == 1 && remaining > 24) {
                val keep = clipped(group.single(), remaining - 12)
                val keptCost = messageCost(keep)
                if (keptCost in 1..remaining) {
                    retained.add(groupIndex to listOf(keep))
                    remaining -= keptCost
                }
            }
            if (remaining <= 24) break
        }
        selected.addAll(retained.sortedBy { it.first }.flatMap { it.second })
        return JSONArray().also { out -> selected.forEach { out.put(it) } }
    }}


/** Version snapshots and expiry metadata are stored locally, separately from the active memory row. */
internal object OrionMemoryLifecycle {
    private const val PREFS = "orion_memory_lifecycle_v1"
    private const val HISTORY = "orion_memory_versions_v1"

    fun setExpiry(context: Context, memoryId: Int, expiresAt: Long): Boolean {
        if (memoryId <= 0 || expiresAt < 0L) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("expiry_$memoryId", expiresAt).apply()
        return true
    }

    fun expiryFor(context: Context, memoryId: Int): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("expiry_$memoryId", 0L)

    fun isActive(context: Context, memoryId: Int, now: Long = System.currentTimeMillis()): Boolean {
        val expiry = expiryFor(context, memoryId)
        return expiry == 0L || expiry > now
    }

    fun archiveBeforeChange(context: Context, memory: Memory, reason: String): Boolean {
        val prefs = context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE)
        val history = runCatching {
            JSONArray(prefs.getString("entries", "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        if (history.length() >= 500) history.remove(0)
        history.put(JSONObject()
            .put("memoryId", memory.id)
            .put("category", memory.category)
            .put("text", memory.text)
            .put("capturedAt", System.currentTimeMillis())
            .put("createdAt", memory.created)
            .put("updatedAt", memory.updated)
            .put("sourceRole", memory.sourceRole)
            .put("confidence", MemoryGovernancePolicy.normalizeConfidence(memory.confidence))
            .put("sensitivity", memory.sensitivity)
            .put("reviewStatus", memory.reviewStatus)
            .put("reason", reason.replace(Regex("[\\r\\n]+"), " ").take(120)))
        return prefs.edit().putString("entries", history.toString()).commit()
    }

    fun history(context: Context, memoryId: Int, includeSensitive: Boolean = false): List<JSONObject> {
        val history = runCatching {
            JSONArray(context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE).getString("entries", "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        return (0 until history.length()).mapNotNull { history.optJSONObject(it) }
            .filter { it.optInt("memoryId") == memoryId }
            .filter { includeSensitive || it.optString("sensitivity") != "sensitive" }
            .map { JSONObject(it.toString()) }
    }

    fun clearExpiry(context: Context, memoryId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("expiry_$memoryId").apply()
    }

    fun forgetHistory(context: Context, memoryId: Int) {
        val prefs = context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE)
        val history = runCatching { JSONArray(prefs.getString("entries", "[]") ?: "[]") }.getOrDefault(JSONArray())
        val kept = JSONArray()
        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue
            if (item.optInt("memoryId") != memoryId) kept.put(item)
        }
        prefs.edit().putString("entries", kept.toString()).apply()
    }

    fun clearHistory(context: Context) {
        context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE).edit().remove("entries").apply()
    }
}

internal data class OrionMcpServerGrant(
    val serverId: String,
    val enabled: Boolean,
    val allowedTools: Set<String>,
    val expiresAt: Long = 0L
) {
    fun active(now: Long = System.currentTimeMillis()): Boolean =
        enabled && serverId.isNotBlank() && (expiresAt == 0L || expiresAt > now)
}

/** Narrow MCP tool-name and grant policy used by protocol parsing and the shared executor. */
internal object OrionMcpPolicy {
    private val safeName = Regex("^[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}$")

    fun validateToolName(name: String): Boolean = name.length in 1..128 && safeName.matches(name)

    fun safeToolSubset(
        grant: OrionMcpServerGrant,
        discovered: List<String>,
        now: Long = System.currentTimeMillis()
    ): List<String> {
        if (!grant.active(now)) return emptyList()
        return discovered.filter { validateToolName(it) && it in grant.allowedTools }.distinct()
    }

    fun requiresOwnerConfirmation(toolName: String, locallyPaired: Boolean): Boolean =
        !locallyPaired || !validateToolName(toolName) || McpConnector.scopeForTool(toolName) != "read"
}
