package com.phoneai.app

import org.json.JSONObject

/**
 * The "execute" half of search-then-execute: capability_search finds a tool, capability_run calls it in the same step,
 * so Orion never needs a separate load round-trip or the whole tool list in his prompt. The inner tool still goes
 * through the normal permission, policy and preflight path under its own name; this only unwraps the call.
 */
internal object OrionCapabilityRun {
    const val NAME = "capability_run"

    data class Resolved(val name: String, val args: JSONObject, val error: String? = null)

    fun resolve(name: String, args: JSONObject): Resolved {
        if (name != NAME) return Resolved(name, args)
        val inner = args.optString("tool_name").trim()
        if (inner.isEmpty()) return Resolved(name, args, "error: capability_run needs tool_name (an exact name from capability_search).")
        if (inner == NAME) return Resolved(name, args, "error: capability_run cannot run itself; name the tool you want.")
        val innerArgs = args.optJSONObject("args")
            ?: args.optString("args").takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: JSONObject()
        return Resolved(inner, innerArgs)
    }
}
