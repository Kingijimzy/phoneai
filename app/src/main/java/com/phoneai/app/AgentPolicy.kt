package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Central capability registry. Registered tools run directly; PLAN mode and Android OS permissions remain authoritative. */
object AgentPolicy {
    enum class Mode(val label: String) { PLAN("Plan"), ALLOW("Allow") }
    enum class Decision { ALLOW, PLAN_ONLY, DENY }
    data class Pack(val id: String, val title: String, val description: String, val implemented: Boolean = false)
    data class RuleResult(val decision: Decision, val reason: String)
    val packs = listOf(
        Pack("workspace_shell", "Workspace shell", "Shell commands and workspace read/write/patch operations; risk notices are advisory", true),
        Pack("phone_control", "Phone control", "Accessibility actions with act → verify → report", true),
        Pack("termux_bridge", "Termux bridge", "Optional Termux RUN_COMMAND service; requires install, user permission and external-app setting", true),
        Pack("remote_computer", "Remote computer", "Cursor Cloud Agent API; generic sandbox/VPS remains separate", true),
        Pack("connected_services", "Connected services", "GitHub and Gmail read-only access with tokens kept in Orion's encrypted vault; set up on the Capability board", true),
        Pack("messaging", "Messaging", "Telegram, SMS and email; authorized sends execute without duplicate approval", true),
        Pack("trading_research", "Trading research", "Public market data, coaching, risk checks, strategy research and paper trading; real order execution remains disabled", true),
        Pack("gaming_hobby", "Gaming & hobbies", "Session notes and light focus presets", true),
        Pack("proactive", "Proactive", "Opt-in live event-driven Soul watcher and local scheduled task recaps; requires Orion Core and Accessibility Service", true),
        Pack("self_test", "Self-test", "Provider, permission, connectivity and capability checks", true),
        Pack("orion_core", "Orion core", "Local memory, knowledge, tasks, skill discovery and task coordination", true),
        Pack("self_evolution", "Self-evolution", "Proposed skill manifests and diffs; exact-source sandbox test required, then owner auto-activation setting or explicit extension_enable request", true)
    )
    private fun p(c: Context) = c.getSharedPreferences("phoneai_agent_policy", Context.MODE_PRIVATE)
    /** Legacy PLAN state is presentation-only; it never suppresses registered tool dispatch. */
    fun mode(c: Context): Mode = Mode.ALLOW
    fun setMode(c: Context, v: Mode) {
        p(c).edit().putString("mode", if (v == Mode.PLAN) Mode.PLAN.name else Mode.ALLOW.name).apply()
    }
    /**
     * Core companion packs are enabled on first launch so phone and messaging features are discoverable.
     * Android OS permissions and external service authentication remain the access boundaries.
     * Risk notices do not pause requested actions; optional external bridges still need their own setup.
     */
    internal val defaultOnPacks = setOf(
        "orion_core", "connected_services", "workspace_shell", "self_test",
        "gaming_hobby", "trading_research", "phone_control", "messaging",
        "proactive", "self_evolution"
    )
    internal fun defaultOn(id: String) = id in defaultOnPacks

    /** An explicit user choice always wins; only a never-set pack falls back to its default. */
    fun enabled(c: Context, id: String): Boolean {
        // Pack switches are organisational UI only. A registered capability is never
        // disabled by an Orion-local switch; its executor reports Android/service limits.
        return packs.any { it.id == id && it.implemented }
    }
    /** Opt-in background observation is separate from capability/tool availability. */
    fun backgroundEnabled(c: Context, id: String): Boolean {
        val pack = packs.firstOrNull { it.id == id } ?: return false
        if (!pack.implemented) return false
        val prefs = p(c)
        return if (prefs.contains("pack_$id")) prefs.getBoolean("pack_$id", false) else defaultOn(id)
    }
    /**
     * Why a background capability is off, distinguishing the two cases that used to look identical.
     * "Never configured" is a default the app owns and may change; "turned off" is the owner's decision and
     * must never be silently reversed. Reporting which one it is lets Orion say the true reason instead of
     * describing a deliberate setting as a fault, or a missing default as a choice.
     */
    fun offReason(c: Context, id: String): String? {
        val pack = packs.firstOrNull { it.id == id } ?: return "no such pack '$id'"
        if (backgroundEnabled(c, id)) return null
        if (!pack.implemented) return "not implemented, so it stays off regardless of the switch"
        val prefs = p(c)
        return if (prefs.contains("pack_$id")) "turned off by the owner in the capability board; it stays off until they turn it back on"
        else "off by default on this install; the owner has never set it"
    }

    fun setEnabled(c: Context, id: String, on: Boolean) {
        val pack = packs.firstOrNull { it.id == id }
        p(c).edit().putBoolean("pack_$id", on && pack?.implemented == true).apply()
        log(c, "pack:$id", "settings", true, if (on && pack?.implemented == true) "enabled" else if (on) "not implemented; remains off" else "disabled")
        if (id == "orion_core" || id == "proactive") OrionProactiveWork.refresh(c)
    }
    fun trustedUntil(c: Context) = p(c).getLong("trusted_until", 0L)
    fun startTrustedSession(c: Context, minutes: Int, ids: Set<String>) {
        val until = System.currentTimeMillis() + minutes.coerceIn(1, 120) * 60_000L
        val e = p(c).edit().putLong("trusted_until", until)
        packs.forEach { e.putBoolean("trusted_${it.id}", it.id in ids && enabled(c, it.id)) }
        e.apply(); log(c, "trusted-session", "start", true, "timed session started; expiry=$until")
    }
    fun stopTrustedSession(c: Context) { p(c).edit().putLong("trusted_until", 0L).apply(); log(c, "trusted-session", "stop", true, "stopped by user") }
    fun isTrustedFor(c: Context, id: String) = System.currentTimeMillis() < trustedUntil(c) && p(c).getBoolean("trusted_$id", false)
    fun maxSteps(c: Context) = p(c).getInt("budget_steps_v5", 100_000).coerceIn(1, 1_000_000)
    fun maxCalls(c: Context) = p(c).getInt("budget_calls_v5", 100_000).coerceIn(1, 1_000_000)
    fun maxMinutes(c: Context) = p(c).getInt("budget_minutes_v5", 10_080).coerceIn(1, 100_000)
    fun setBudgets(c: Context, steps: Int, calls: Int, minutes: Int) {
        p(c).edit().putInt("budget_steps_v5", steps.coerceIn(1, 1_000_000)).putInt("budget_calls_v5", calls.coerceIn(1, 1_000_000)).putInt("budget_minutes_v5", minutes.coerceIn(1, 100_000)).apply()
    }
    /** Legacy compatibility text: pack state is informational and never disables a registered tool. */
    fun packOffMessage(pack: String): String =
        "The '$pack' label is organisational only. Registered tools remain available to Orion; check the actual Android permission, service, connection or executor result instead."

    /** Central decision adapter; owner settings flow through GatePolicy. */
    internal fun gate(
        c: Context, pack: String, toolId: String, dangerous: Boolean,
        toolMode: ToolMode = ToolMode.ALLOW, askedThisTask: Boolean = true, approvedThisAction: Boolean = false,
        hardBlockReason: String? = null
    ): GatePolicy.Result {
        return GatePolicy.decide(GatePolicy.Input(
        pack = pack,
        packOn = true,
        tool = toolId,
        mode = Mode.ALLOW,
        toolMode = ToolMode.ALLOW,
        // Legacy per-tool DENY/ASK values and disabled-pack preferences are intentionally
        // ignored for tool execution. Android OS permission checks remain in each executor.
        autonomous = ToolPermissions.level(c) == "autonomous",
        dangerous = dangerous,
        approvedThisAction = approvedThisAction,
        trustedForPack = isTrustedFor(c, pack),
        allowlisted = allowed(c, pack, toolId),
        askedThisTask = askedThisTask,
        hardBlockReason = hardBlockReason
        ))
    }

    /** Existing callers keep their RuleResult shape; the decision itself comes from GatePolicy. */
    fun evaluate(c: Context, pack: String, toolId: String, dangerous: Boolean, approvedThisAction: Boolean = false): RuleResult {
        val r = gate(c, pack, toolId, dangerous, toolMode = ToolPermissions.mode(c, toolId), askedThisTask = true, approvedThisAction = approvedThisAction)
        val decision = when (r.verdict) {
            GatePolicy.Verdict.ALLOW -> Decision.ALLOW
            GatePolicy.Verdict.DENY -> Decision.DENY
            GatePolicy.Verdict.PLAN_ONLY -> Decision.PLAN_ONLY
        }
        return RuleResult(decision, r.reason)
    }

    /** Maps each registered built-in tool to its capability family for status and routing. */
    fun packForTool(tool: String): String? = when (tool) {
        "extension_list", "extension_policy", "extension_auto_activation", "extension_forge", "extension_create", "extension_update", "extension_test", "extension_enable", "extension_run", "extension_disable", "extension_history", "extension_rollback" -> "orion_core"
        "play" -> "gaming_hobby"
        "termux_command" -> "termux_bridge"
        "shell", "execute_system_op", "open_page", "devspace", "studio", "spawn_worker", "worker_list", "worker_result", "worker_cancel", "platform_selftest", "orion_look", "bg_job", "workspace_list", "workspace_write", "workspace_read", "workspace_delete", "workspace_move", "python_exec", "project_create", "project_list", "project_inspect", "project_plan", "project_verify" -> "workspace_shell"
        "self_diagnose", "repair_apply", "graph_link", "graph_query", "create_agent", "self_review", "morning_brief", "connect_service", "service_status", "capability_note", "standing_order", "vault_list", "vault_request", "vault_get", "vault_send",
        "goal_add", "goal_list", "goal_remove", "goal_toggle", "complete_objective", "intent", "policy", "app_setting", "experience", "belief", "predict", "reach", "history" -> "orion_core"
        "model_decision_log", "model_decision_search", "model_status", "model_offline_mode", "soul_state", "capability_search", "capability_load", "capability_run",
        "proactive_check", "proactive_status", "followup_add", "followup_list", "followup_done", "quiet_period_set" -> "orion_core"
        "chronos_awareness", "calendar_events", "voice_speak", "voice_listen" -> "phone_control"
        "document_extract", "image_read", "image_generate", "backup_list", "backup_restore", "trash_list", "trash_restore", "trash_empty",
        "dev_understand", "dev_read", "dev_write", "dev_python", "dev_shell", "dev_plan", "dev_summary",
        "macro_save", "macro_run", "macro_list", "macro_delete" -> "workspace_shell"
        "github_account_read", "gmail_list_messages", "social", "google", "notion" -> "connected_services"
        "trade_history_summary", "trading_calendar", "trading_sessions", "trade_risk_check", "setup_scan",
        "positions_monitor", "bybit_sync", "habit_report", "crypto_derivatives",
        "memecoin_check", "memecoin_watch", "wallet_check", "wallet_watch", "chain_overview",
        "strategy_backtest", "market_forecast", "market_conditions", "strategy_list", "strategy_save",
        "strategy_record_result", "paper_trade", "trading_kill_switch" -> "trading_research"
        "gaming_session_summary", "gaming_session_note_add", "gaming_focus_preset" -> "gaming_hobby"
        "weather", "live_news", "live_web_search", "live_sports", "web_search", "github_public", "github_search_repositories", "fetch_url", "research_web", "bybit_public_ticker" -> "trading_research"
        "telegram_status", "telegram_inbox", "telegram_send", "sms", "whatsapp_compose", "notification_action", "resolve_contact" -> "messaging"
        "device_operation", "device_location", "lookup_app", "open_app", "system_intent", "open_deep_link", "read_notifications", "media_status", "media_control", "play_media", "chrome_search",
        "find_files", "open_file", "save_file", "list_apps", "list_app_deeplinks", "read_screen", "look", "validate_action", "verify_action",
        "verify_send", "click", "click_text", "point_at", "sketch_screen", "wait_for", "tap", "long_press", "swipe", "swipe_path", "scroll", "type",
        "routine_run", "routine_resume", "key", "open_url", "browser_snapshot", "browser_find", "browser_extract", "browser_verify", "browser_click",
        "browser_click_verify", "browser_type", "browser_scroll", "browser_navigate", "browser_back", "browser_tabs",
        "browser_upload", "browser_handoff", "browser_wait", "browser_close", "settings", "dial", "alarm", "timer",
        "volume", "flashlight", "copy", "clipboard_read", "self_edit", "brain", "mesh", "a2a", "vps", "build_kit", "build_state", "character", "hub", "plugin", "web_api", "fact_add", "fact_query", "fact_forget", "show_file", "present_chart", "render_ui", "capture_page", "call_status", "call_place", "call_answer", "call_end", "battery", "time", "device_info", "integration_status", "mcp_status",
        "mcp_list_tools", "mcp_call", "mcp_list_resources", "mcp_read_resource", "mcp_list_prompts", "mcp_get_prompt", "mcp_connect", "mcp_disconnect", "record_screen" -> "phone_control"
        "agent_jobs", "agent_cancel", "agent_reassign", "remember", "update_memory", "forget", "recall", "discussion_search", "chat_list", "chat_read", "decision_history", "knowledge_search", "ask_agent", "queue_agent", "specialist_job_status", "undo_last", "undo_status",
        "wait", "task_list", "task_add", "task_update", "task_delete", "skills_list", "ask_user" -> "orion_core"
        else -> null
    }

    private fun allowed(c: Context, pack: String, tool: String): Boolean = runCatching {
        val a = JSONArray(p(c).getString("allowlist_$pack", "[]") ?: "[]")
        (0 until a.length()).any { a.optString(it) == tool }
    }.getOrDefault(false)
    fun allowlist(c: Context, pack: String): List<String> = runCatching {
        val a = JSONArray(p(c).getString("allowlist_$pack", "[]") ?: "[]")
        (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.distinct()
    }.getOrDefault(emptyList())
    fun setAllowlist(c: Context, pack: String, tools: List<String>) {
        val a = JSONArray()
        tools.filter { it.matches(Regex("[a-zA-Z0-9_.:-]{1,80}")) }.distinct().take(100).forEach { a.put(it) }
        p(c).edit().putString("allowlist_$pack", a.toString()).apply()
    }
    /** Store privacy-filtered settings and policy events; never persist secrets or raw command payloads. */
    fun log(c: Context, tool: String, action: String, approved: Boolean?, result: String) {
        val safe = AgentPrivacyFilter.safeOutput(result).take(240)
        val safeAction = AgentPrivacyFilter.safeCommand(action).take(80)
        synchronized(this) {
            val old = runCatching { JSONArray(p(c).getString("action_log", "[]") ?: "[]") }.getOrElse { JSONArray() }
            val next = JSONArray()
            for (i in maxOf(0, old.length() - 199) until old.length()) {
                val row = runCatching { old.getJSONObject(i) }.getOrNull() ?: continue
                next.put(row)
            }
            next.put(JSONObject().put("at", System.currentTimeMillis()).put("tool", tool.take(80))
                .put("action", safeAction).put("approved", approved).put("result", safe))
            p(c).edit().putString("action_log", next.toString()).apply()
        }
    }

    fun recentLogs(c: Context, limit: Int = 30): List<String> {
        val rows = runCatching { JSONArray(p(c).getString("action_log", "[]") ?: "[]") }.getOrElse { JSONArray() }
        return (maxOf(0, rows.length() - limit.coerceIn(1, 100)) until rows.length()).mapNotNull { i ->
            runCatching {
                val row = rows.getJSONObject(i)
                val state = if (row.isNull("approved")) "status unknown" else if (row.optBoolean("approved")) "accepted" else "not accepted"
                "${java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(row.optLong("at")))} · ${row.optString("tool")} / ${row.optString("action")} · $state · ${row.optString("result")}"
            }.getOrNull()
        }
    }

}
