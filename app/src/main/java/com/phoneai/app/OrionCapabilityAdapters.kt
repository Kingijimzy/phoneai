package com.phoneai.app

import org.json.JSONObject

/**
 * One dispatch boundary for every capability family.
 *
 * Adapters deliberately do not reimplement backend behavior: the existing hardened executors
 * remain the source of truth for shell/runtime selection, Android actions, browser sessions,
 * MCP pairing, file scope, and skill authorization. This layer gives every registered tool one
 * stable route and a single point for future backend replacement/health instrumentation.
 */
internal object OrionCapabilityAdapters {
    enum class Backend {
        SHELL, PYTHON, FILES, BROWSER, MCP, DEVICE, SKILLS, INTEGRATIONS, COMMUNICATION, MEMORY, TASKS, RESEARCH, UTILITIES, DIAGNOSTICS, TRADING_READONLY, TRADING_DESK, GAMING, RUNTIME_STATE, DEV
    }

    data class Route(val backend: Backend, val tool: String)

    private val toolsByBackend: Map<Backend, Set<String>> = mapOf(
        Backend.SHELL to setOf("shell", "termux_command", "execute_system_op", "open_page", "devspace", "studio", "spawn_worker", "worker_list", "worker_result", "worker_cancel", "platform_selftest", "orion_look", "bg_job"),
        Backend.PYTHON to setOf(
            "python_exec", "workspace_list", "extension_list", "extension_policy", "extension_auto_activation", "extension_forge", "extension_create", "extension_update", "extension_test",
            "extension_enable", "extension_run", "extension_disable", "extension_history", "extension_rollback"
        ),
        Backend.FILES to setOf("find_files", "open_file", "save_file", "workspace_write", "workspace_read", "workspace_delete", "workspace_move", "backup_list", "backup_restore", "trash_list", "trash_restore", "trash_empty", "project_create", "project_list", "project_inspect", "project_plan", "project_verify", "document_extract", "image_read", "image_generate"),
        Backend.BROWSER to setOf(
            "open_url", "browser_snapshot", "browser_find", "browser_extract", "browser_verify",
            "browser_click", "browser_click_verify", "browser_type", "browser_scroll",
            "browser_navigate", "browser_back", "browser_handoff", "browser_wait",
            "browser_tabs", "browser_upload", "browser_close"
        ),
        Backend.DIAGNOSTICS to setOf("self_diagnose", "repair_apply"),
        Backend.MCP to setOf("mcp_status", "mcp_list_tools", "mcp_call", "mcp_list_resources", "mcp_read_resource", "mcp_list_prompts", "mcp_get_prompt", "mcp_connect", "mcp_disconnect"),
        Backend.DEVICE to setOf(
            "lookup_app", "open_app", "system_intent", "open_deep_link", "whatsapp_compose", "read_notifications",
            "media_status", "media_control", "play_media", "chrome_search", "resolve_contact",
            "list_apps", "list_app_deeplinks", "read_screen", "validate_action", "verify_action",
            "verify_send", "click", "click_text", "point_at", "sketch_screen", "wait_for", "tap", "long_press", "swipe",
            "swipe_path", "scroll", "type", "key", "look", "play", "record_screen",
            "chronos_awareness", "calendar_events", "voice_speak", "voice_listen",
            "routine_run", "routine_resume", "device_operation"
        ),
        Backend.SKILLS to setOf("skills_list"),
        Backend.INTEGRATIONS to setOf("integration_status", "service_status", "connect_service",
            "github_account_read", "gmail_list_messages", "social", "google", "notion", "vault_list", "vault_request", "vault_get", "vault_send", "capability_note"),
        Backend.COMMUNICATION to setOf("telegram_status", "telegram_inbox", "telegram_send", "dial", "sms", "notification_action"),
        Backend.MEMORY to setOf("remember", "update_memory", "forget", "recall", "discussion_search", "chat_list", "chat_read", "decision_history", "record_decision", "knowledge_search",
            "graph_link", "graph_query", "self_review", "undo_last", "undo_status"),
        Backend.TASKS to setOf("agent_jobs", "agent_cancel", "agent_reassign", "ask_agent", "queue_agent", "specialist_job_status", "create_agent", "task_list", "task_add", "task_update",
            "task_delete", "complete_objective", "ask_user", "morning_brief", "standing_order",
            "goal_add", "goal_list", "goal_remove", "goal_toggle", "intent", "policy", "app_setting", "experience", "belief", "predict", "reach", "history",
            "proactive_check", "proactive_status", "followup_add", "followup_list", "followup_done", "quiet_period_set"),
        Backend.RESEARCH to setOf("web_search", "live_news", "live_web_search", "fetch_url", "research_web",
            "weather", "github_public", "github_search_repositories", "bybit_public_ticker", "live_sports"),
        Backend.UTILITIES to setOf("settings", "alarm", "timer", "volume", "flashlight", "copy", "clipboard_read", "self_edit", "brain", "mesh", "a2a", "vps", "build_kit", "build_state", "character", "hub", "plugin", "web_api", "fact_add", "fact_query", "fact_forget", "show_file", "present_chart", "render_ui", "capture_page", "call_status", "call_place", "call_answer", "call_end",
            "battery", "time", "wait", "device_info", "device_location"),
        Backend.TRADING_READONLY to setOf("trade_history_summary"),
        Backend.TRADING_DESK to setOf("trading_calendar", "trading_sessions", "trade_risk_check", "setup_scan", "strategy_backtest", "market_forecast", "market_conditions", "strategy_list", "strategy_save", "strategy_record_result", "paper_trade", "trading_kill_switch", "positions_monitor", "bybit_sync", "habit_report", "crypto_derivatives", "memecoin_check", "memecoin_watch", "wallet_check", "wallet_watch", "chain_overview"),
        Backend.GAMING to setOf("gaming_session_summary", "gaming_session_note_add", "gaming_focus_preset"),
        Backend.RUNTIME_STATE to setOf("model_decision_log", "model_decision_search", "model_status", "model_offline_mode", "soul_state", "capability_search", "capability_load", "capability_run"),
        Backend.DEV to setOf(
            "dev_understand", "dev_read", "dev_write", "dev_python", "dev_shell", "dev_plan", "dev_summary",
            "macro_save", "macro_run", "macro_list", "macro_delete"
        )
    )

    private val backendByTool: Map<String, Backend> = buildMap {
        toolsByBackend.forEach { (backend, names) ->
            names.forEach { name ->
                require(put(name, backend) == null) { "Tool '$name' is assigned to more than one capability adapter." }
            }
        }
    }

    /** Resolve only tools that exist in the authoritative tool registry. */
    fun route(tool: String): Route? {
        if (ToolRegistry.find(tool) == null) return null
        val backend = backendByTool[tool] ?: return null
        return Route(backend, tool)
    }

    fun routes(): List<Route> = ToolRegistry.all.mapNotNull { route(it.name) }

    /**
     * The Agent's real tool dispatch enters here. An unknown tool fails closed; all known tools
     * are sent to their established backend implementation after the family route is resolved.
     */
    fun dispatch(tool: String, args: JSONObject, executor: (Route, JSONObject) -> String): String {
        val route = route(tool) ?: return "error: no capability adapter is registered for '$tool'."
        return try {
            executor(route, args)
        } catch (e: Exception) {
            "error: ${route.backend.name.lowercase()} adapter failed for '$tool' (${e.javaClass.simpleName})."
        }
    }
}
