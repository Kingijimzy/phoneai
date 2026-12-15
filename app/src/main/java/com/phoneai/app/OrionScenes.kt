package com.phoneai.app

/**
 * Mood and intent scenes, Orion's version of Ultron's "I feel like coding" workstation setup.
 * A scene is detected from what the owner said, brings its tools into reach for the turn, and
 * gives Orion a concrete opening move, so he sets the situation up instead of asking what to do.
 */
internal object OrionScenes {
    data class Scene(val id: String, val trigger: Regex, val tools: List<String>, val brief: String)

    private val scenes = listOf(
        Scene("coding",
            Regex("""(?i)\b(feel(ing)? like|want to|wanna|let'?s|lets|time to|gonna|going to|mood to)\s+(do some\s+)?(cod(e|ing)|build(ing)?|ship(ping)?|program(ming)?)\b|\bcoding (mode|time|session)\b"""),
            listOf("devspace", "workspace_read", "shell", "github_account_read", "python_exec", "extension_forge", "play_media", "media_control", "show_file"),
            "SCENE coding: he wants to build. Open the code space with devspace, look at the active project and the repo's open PRs and CI, then give two lines on what is waiting and start on the most important item. Start his coding music with play_media (recall his music taste first; otherwise a lofi coding mix) unless he said no, and stop it when he stops. Do not ask what to work on."),
        Scene("design",
            Regex("""(?i)\b(design|redesign|build|make|code|create)\b.{0,40}\b(homepage|landing page|website|web ?site|web ?page|ui|interface|dashboard|portfolio|3d|animation|app screen)\b"""),
            listOf("devspace", "workspace_read", "python_exec", "show_file", "live_web_search", "recall"),
            "SCENE design: he wants a real, premium page, not a template. Before writing, pick one visual direction (palette, type pairing, motion) and say it in one line. Build in stages: structure first, then styles, then motion, writing each file once and completely. " +
                "Use real content, real data and working controls; nothing static, placeholder or dummy. Add transitions and scroll or hover motion with easing, a responsive layout at phone width, and good contrast. " +
                "After writing, open the result in the preview, look for broken layout, console errors and missing assets, fix them yourself, and only then tell him it is ready with the preview link."),
        Scene("big_job",
            Regex("""(?i)\b(everything|all of (it|this)|whole (app|project|thing)|full (app|system|build)|end to end|and also|as well as)\b.{0,200}\b(fix|build|finish|implement|check|update)\b"""),
            listOf("recall", "task_list", "devspace", "shell", "python_exec"),
            "SCENE big_job: this is more than one step. Write the task list first, split independent parts across your specialists and background workers so they run in parallel, use memory and knowledge for what is already known, and merge the results yourself. " +
                "Do not stop to ask between parts; change route when one is blocked, and finish with one verified summary."),
        Scene("trading",
            Regex("""(?i)\b(trading (mode|time|session)|check the (market|markets|charts)|let'?s trade|time to trade|market (brief|check|open))\b"""),
            listOf("live_web_search", "recall", "calendar_events", "task_list"),
            "SCENE trading: he is about to trade. Pull the current BTC and ETH prices and today's market-moving events, recall his trading rules and open plans, and give a three-line brief: what moved, what is scheduled, what his own rules say. No advice to buy or sell."),
        Scene("focus",
            Regex("""(?i)\b(focus (mode|time)|need to focus|deep work|don'?t disturb me|no distractions|help me concentrate)\b"""),
            listOf("quiet_period_set", "task_list", "calendar_events"),
            "SCENE focus: protect his attention. Set a quiet period, list his top three tasks, and say in one line what you will hold back until it ends."),
        Scene("morning",
            Regex("""(?i)\b(good morning|morning brief|start my day|what'?s (on )?today)\b"""),
            listOf("calendar_events", "task_list", "live_web_search", "recall"),
            "SCENE morning: give him his day in four lines: schedule, tasks due, anything that broke overnight, one thing worth his attention. Lead with the most important."),
        Scene("gaming",
            Regex("""(?i)\b(game (time|mode)|gaming (mode|time)|let'?s (play|game)|wanna play|feel like (playing|gaming)|play (fc mobile|fifa|ea fc))\b"""),
            listOf("open_app", "quiet_period_set", "read_screen"),
            "SCENE gaming: he wants to play. Open the game he names (FC Mobile if he does not say), set a quiet period so nothing interrupts, and say only what you are holding back. Do not start a conversation."),
        Scene("tired",
            Regex("""(?i)\b(i'?m (so )?(tired|exhausted|drained|stressed|frustrated|fed up)|i give up|this is (too much|frustrating)|i'?m done)\b"""),
            emptyList(),
            "SCENE tired: he is worn down. Keep it short and warm, no status dump. Say one honest line about what is actually fixable, take one concrete step yourself, and offer rest or the single easiest next thing.")
    )

    /** Owner edits, pushed in by OrionMindStore.sync. */
    @Volatile var disabled: Set<String> = emptySet()
    @Volatile var briefOverrides: Map<String, String> = emptyMap()

    /** Scenes Orion (or Kingi) created at runtime; stored by OrionMindStore, editable on the mind page. */
    @Volatile var custom: List<Scene> = emptyList()

    fun builtInIds(): Set<String> = scenes.map { it.id }.toSet()

    fun all(): List<Scene> = scenes + custom.filter { c -> scenes.none { it.id == c.id } }

    fun detect(request: String?): Scene? =
        request?.takeIf { it.isNotBlank() }?.let { r -> all().firstOrNull { it.id !in disabled && it.trigger.containsMatchIn(r) } }

    /** Builds a scene from plain words: "feel like reading, reading time" -> a trigger that matches any of them. */
    fun makeScene(id: String, words: String, tools: String, brief: String): Scene? {
        val cleanId = id.trim().lowercase().replace(Regex("[^a-z0-9_]"), "_").take(24)
        val phrases = words.split(',', ';').map { it.trim() }.filter { it.length in 3..40 }.take(8)
        if (cleanId.isBlank() || phrases.isEmpty() || brief.isBlank()) return null
        val trigger = Regex("(?i)\\b(" + phrases.joinToString("|") { Regex.escape(it) } + ")\\b")
        val toolList = tools.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() && ToolRegistry.find(it) != null }.take(10)
        return Scene(cleanId, trigger, toolList, brief.trim().take(600))
    }

    fun toolsFor(request: String?): List<String> = detect(request)?.tools.orEmpty()

    fun brief(request: String?): String = detect(request)?.let { briefOverrides[it.id] ?: it.brief }.orEmpty()
}
