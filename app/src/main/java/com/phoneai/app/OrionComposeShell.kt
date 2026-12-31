package com.phoneai.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.rounded.Send
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.horizontalScroll
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF050505)
private val Panel = Color(0xFF141414)
private val PanelRaised = Color(0xFF202020)
private val Silver = Color(0xFFBFC5CC)
private val GraphiteAccent = Color(0xFF292D32)
private val Copy = Color(0xFFF5F5F5)
private val Muted = Color(0xFF9B9B9B)
private val Hairline = Color(0xFF303030)

@Composable
fun OrionComposeShell(
    status: String,
    onOpenChat: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenSettings: (String?) -> Unit,
    onOpenUtilities: () -> Unit,
    onOpenTrading: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenAgents: () -> Unit = {},
    onOpenSoulEngine: () -> Unit = {},
    onOpenExtensions: () -> Unit = {},
    onOpenFeature: (String) -> Unit = {}
) {
    var selected by remember { mutableStateOf("Home") }
    val scheme = darkColorScheme(
        primary = Silver,
        onPrimary = Ink,
        background = Ink,
        surface = Panel,
        onSurface = Copy,
        secondary = GraphiteAccent
    )
    MaterialTheme(colorScheme = scheme) { OrionType {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Column(Modifier.fillMaxSize()) {
                androidx.activity.compose.BackHandler(selected != "Home") { selected = "Home" }
                if (selected != "Home") Text("‹ Home", color = Copy, fontSize = 14.sp,
                    modifier = Modifier.padding(start = 14.dp, top = 8.dp).pressScale(0.94f).orionGlass(RoundedCornerShape(50), 2)
                        .clickable(role = Role.Button) { selected = "Home" }.padding(horizontal = 16.dp, vertical = 10.dp))
                AnimatedContent(
                    targetState = selected,
                    modifier = Modifier.weight(1f).navigationBarsPadding(),
                    transitionSpec = {
                        (androidx.compose.animation.fadeIn(tween(Theme.MOTION_MEDIUM_MS)) +
                            androidx.compose.animation.slideInVertically(tween(Theme.MOTION_SLOW_MS, easing = FastOutSlowInEasing)) { it / 18 }) togetherWith
                            (androidx.compose.animation.fadeOut(tween(Theme.MOTION_FAST_MS)) +
                                androidx.compose.animation.slideOutVertically(tween(Theme.MOTION_FAST_MS)) { -it / 30 })
                    },
                    label = "orion-page"
                ) { page ->
                    when (page) {
                        "Home" -> HomePage(status, onOpenChat, onOpenVoice, onOpenBrowser, onOpenTasks, onOpenUtilities, onOpenSettings, onOpenTrading, onOpenAgents, onOpenMemory, onOpenFeature) { selected = it }
                        "Tools" -> ToolsPage(onOpenFeature)
                        else -> SettingsPage(onOpenSettings, onOpenFeature)
                    }
                }
            }
        }
    } }
}

@Composable
private fun HomePage(
    status: String,
    onOpenChat: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenUtilities: () -> Unit,
    onOpenSettings: (String?) -> Unit,
    onOpenTrading: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenFeature: (String) -> Unit,
    onPage: (String) -> Unit
) {
    val context = LocalContext.current
    val entityName = Prefs.orionEntityName(context)
    val setupNeeded = status.contains("0 AI provider", true)
    val controlOff = status.contains("not enabled", true)
    val greeting = remember {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (hour < 5) "Still up?" else if (hour < 12) "Good morning." else if (hour < 17) "Good afternoon." else "Good evening."
    }
    var job by remember { mutableStateOf<OrionCurrentJob.Record?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        job = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { OrionCurrentJob.resumeCard(context) }.getOrNull() }
    }
    // Whatever is asked here lands in the one conversation and is sent straight away.
    fun ask(text: String) {
        context.startActivity(Intent(context, MainChatActivity::class.java)
            .putExtra(MainChatActivity.EXTRA_INITIAL_PROMPT, text)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }
    var draft by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Ink).orionAmbient(orionMoodLight(OrbView.Mode.IDLE, false)).orionAurora(.3f).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(entityName, color = Copy, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            RoundAction(Icons.Rounded.Settings, "Open system settings", 42) { onPage("Settings") }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(greeting, color = Copy, fontSize = 24.sp, fontFamily = FontFamily.Serif)
            Text(
                when {
                    setupNeeded -> "Connect an AI provider to begin. Tap here."
                    controlOff -> "I can talk. Phone actions need access. Tap here."
                    else -> status
                },
                color = if (setupNeeded || controlOff) OrionUiPalette.warning else Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { if (setupNeeded) onOpenSettings("providers") else if (controlOff) onOpenSettings("permissions") }.padding(4.dp)
            )
            job?.let { unfinished ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).pressScale(0.97f).clickable { job = null; ask("continue") }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Unfinished", color = OrionAuroraCyan, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Text(unfinished.objective, color = Copy, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, "Resume", tint = Muted, modifier = Modifier.size(22.dp))
                }
            }
        }
        // Accounts Orion is linked to sit in the web beside his own places.
        val linkedApps by androidx.compose.runtime.produceState(initialValue = OrionLinkedCache.last()) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { OrionLinkedCache.compute(context) }
        }
        val linked = OrionNodes.linked(linkedApps.first, linkedApps.second)
        val apps = OrionNodes.all.filter { it.id in linked && !it.alwaysLinked }.take(8)
            .map { app -> OrionWebNode(app.label, glyph = app.glyph) { OrionPages.open(context, OrionNodes.pageFor(app.id)) } }
        val hubs = listOfNotNull(
            OrionWebHub("Work", Icons.Rounded.TaskAlt, listOf(
                OrionWebNode("Tasks", Icons.Rounded.TaskAlt, open = onOpenTasks),
                OrionWebNode("Browser", Icons.Rounded.Public, open = onOpenBrowser),
                OrionWebNode("Files", Icons.Rounded.Memory, open = { onOpenFeature("workspace") }),
                OrionWebNode("Terminal", Icons.Rounded.Tune, open = { onOpenFeature("terminal") }),
                OrionWebNode("Cloud code", Icons.Rounded.SmartToy, open = { onOpenFeature("cloud_coding") }),
                OrionWebNode("Canvas", Icons.Rounded.Widgets, open = { context.startActivity(Intent(context, OrionCanvasActivity::class.java)) }),
                OrionWebNode("Library", Icons.Rounded.Widgets, open = { context.startActivity(Intent(context, OrionLibraryActivity::class.java)) }),
                OrionWebNode("Team", Icons.Rounded.SmartToy, open = onOpenAgents)
            )),
            OrionWebHub("Mind", Icons.Rounded.Memory, listOf(
                OrionWebNode("Memory", Icons.Rounded.Memory, open = onOpenMemory),
                OrionWebNode("Knowledge", Icons.Rounded.Hub, open = { onOpenFeature("knowledge_graph") }),
                OrionWebNode("Teach", Icons.Rounded.AutoAwesome, open = onOpenUtilities),
                OrionWebNode("Soul", Icons.Rounded.Hub, open = { onOpenFeature("soul_engine") }),
                OrionWebNode("Watcher", Icons.Rounded.Bolt, open = { onOpenFeature("watcher") }),
                OrionWebNode("Proactive", Icons.Rounded.Bolt, open = { onOpenFeature("proactive") })
            )),
            OrionWebHub("Trade & play", Icons.Rounded.Bolt, listOf(
                OrionWebNode("Trading", Icons.Rounded.Bolt, open = onOpenTrading),
                OrionWebNode("Gaming", Icons.Rounded.SmartToy, open = { onOpenFeature("gaming") }),
                OrionWebNode("Device", Icons.Rounded.Tune, open = { onOpenFeature("device_utilities") }),
                OrionWebNode("Gemini", Icons.Rounded.Mic, open = { onOpenFeature("gemini_live") })
            )),
            OrionWebHub("System", Icons.Rounded.Shield, listOf(
                OrionWebNode("All tools", Icons.Rounded.Widgets, open = { onPage("Tools") }),
                OrionWebNode("Access", Icons.Rounded.Tune, open = { onOpenSettings("permissions") }),
                OrionWebNode("Approval", Icons.Rounded.Shield, open = { onOpenFeature("agent_control") }),
                OrionWebNode("Board", Icons.Rounded.Public, open = { onOpenFeature("capabilities") }),
                OrionWebNode("Report", Icons.Rounded.Shield, open = { onOpenFeature("capability_report") }),
                OrionWebNode("Lab", Icons.Rounded.AutoAwesome, open = { onOpenFeature("extensions") }),
                OrionWebNode("Termux", Icons.Rounded.Tune, open = { onOpenFeature("termux_bridge") }),
                OrionWebNode("Control", Icons.Rounded.Settings, open = { onOpenFeature("owner_control") })
            )),
            if (apps.isEmpty()) null else OrionWebHub("Apps", Icons.Rounded.Public, apps)
        )
        OrionHomeNetwork(hubs, onOpenVoice, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "What were we doing last?" to "What were we working on last, and where did we stop?",
                "Plan my day" to "Help me plan my day from what you know I have going on.",
                "Check my phone" to "Check my phone: battery, storage and anything that needs my attention.",
                "What did you notice?" to "What have you noticed lately that I should know about?"
            ).forEach { (label, prompt) ->
                Text(label, color = Copy, fontSize = 13.sp,
                    modifier = Modifier.pressScale(0.94f).orionGlass(RoundedCornerShape(50), 2).clickable(role = Role.Button) { ask(prompt) }.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0x1FFFFFFF), OrionAuroraBlue.copy(alpha = .30f))))
                    .border(0.6.dp, Color(0x30FFFFFF), RoundedCornerShape(26.dp)).padding(start = 18.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                    if (draft.isEmpty()) Text("Ask anything…", color = OrionUiPalette.secondaryText, fontSize = 15.sp)
                    BasicTextField(value = draft, onValueChange = { draft = it }, maxLines = 4,
                        textStyle = TextStyle(color = Copy, fontSize = 15.sp, fontFamily = OrionFont), cursorBrush = SolidColor(OrionAuroraCyan),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Message Orion" })
                }
                if (draft.isBlank()) OrionChatCallSwitch(onChat = onOpenChat, onCall = { onOpenFeature("live") })
                else Box(
                    Modifier.pressScale(0.86f).size(42.dp).clip(CircleShape).background(Color.White)
                        .clickable(role = Role.Button) { ask(draft.trim()); draft = "" }
                        .semantics { contentDescription = "Send message" },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Send, null, tint = Ink, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier.pressScale(0.88f).size(size.dp).orionGlass(CircleShape, 2)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Copy, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun ToolsPage(onOpenFeature: (String) -> Unit) {
    var showRegisteredTools by remember { mutableStateOf(false) }

    data class Feature(
        val title: String,
        val detail: String,
        val icon: androidx.compose.ui.graphics.vector.ImageVector,
        val route: String
    )
    val groups = listOf(
        "EVERYDAY ASSISTANT" to listOf(
            Feature("Chat with Orion", "The main conversation, commands and image attachments", Icons.Rounded.ChatBubbleOutline, "chat"),
            Feature("Live conversation", "Speak with Orion using the standard voice experience", Icons.Rounded.GraphicEq, "live"),
            Feature("Orion Browser", "Open pages and run assisted research", Icons.Rounded.Public, "browser"),
            Feature("Tasks & workflows", "Saved tasks, reminders and repeatable routines", Icons.Rounded.TaskAlt, "tasks")
        ),
        "WORK, MEMORY & LEARNING" to listOf(
            Feature("Agent workspace", "Trading Coach, Research, Code, Planner and Writer agents", Icons.Rounded.SmartToy, "agents"),
            Feature("Teach mode", "Teach Orion a workflow and review recorded steps", Icons.Rounded.AutoAwesome, "teach"),
            Feature("Memory", "Review, edit, pin and manage remembered information", Icons.Rounded.Memory, "memory"),
            Feature("Knowledge graph", "Explore linked knowledge and saved context", Icons.Rounded.Hub, "knowledge_graph"),
            Feature("Proactive work", "Scheduled briefings and proactive task controls", Icons.Rounded.Bolt, "proactive")
        ),
        "TRADING, GAMES & DEVICE" to listOf(
            Feature("Trading desk", "Market tools, watchlists, journal and analysis", Icons.Rounded.TaskAlt, "trading"),
            Feature("Gaming Coach", "Game-focused coaching and supported device workflows", Icons.Rounded.SmartToy, "gaming"),
            Feature("Device utilities", "Network Radar, Game Sentinel and file tools", Icons.Rounded.Tune, "device_utilities")
        ),
        "SYSTEM, EXTENSIONS & DEVELOPMENT" to listOf(
            Feature("Soul Engine", "System dashboard, readiness and self-tests", Icons.Rounded.Hub, "soul_engine"),
            Feature("Watcher", "Background watcher status and controls", Icons.Rounded.Bolt, "watcher"),
            Feature("Self-extension lab", "Build, sandbox-test and manage reusable extensions", Icons.Rounded.AutoAwesome, "extensions"),
            Feature("Terminal", "Termux bridge and supported terminal workflows", Icons.Rounded.Tune, "terminal"),
            Feature("Workspace files", "Scoped file workspace with allowlisted operations", Icons.Rounded.Memory, "workspace"),
            Feature("Cloud coding agent", "Connected coding-agent workspace", Icons.Rounded.SmartToy, "cloud_coding"),
            Feature("Capability & integrations board", "Connected services, permissions and capability gaps", Icons.Rounded.Public, "capabilities"),
            Feature("Capability report", "Inspect the current capability and readiness report", Icons.Rounded.Shield, "capability_report"),
            Feature("Approval & capabilities", "Approval mode, trusted sessions and tool access", Icons.Rounded.Shield, "agent_control"),
            Feature("Termux bridge", "Optional external terminal runtime with explicit approval", Icons.Rounded.Tune, "termux_bridge"),
            Feature("Owner Control Center", "Private autonomy, recovery, extension and Watcher controls", Icons.Rounded.Settings, "owner_control")
        ),
        "ADVANCED VOICE" to listOf(
            Feature("Gemini Live (experimental)", "Optional live provider mode; uses its own API quota", Icons.Rounded.Mic, "gemini_live")
        )
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        PageHeading("Feature directory", "Every major Orion destination, grouped by what it helps you do.")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
                .border(1.dp, Hairline, RoundedCornerShape(14.dp)).padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Widgets, null, tint = Silver, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Platform map", color = Copy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${groups.sumOf { it.second.size }} destinations · ${ToolRegistry.all.size} registered tools", color = Muted, fontSize = 11.sp)
            }
            Text("DIRECT", color = Silver, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }

        groups.forEach { (heading, features) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(heading, color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                features.forEach { feature ->
                    ActionRow(feature.title, feature.detail, feature.icon) { onOpenFeature(feature.route) }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel)
                .border(1.dp, Hairline, RoundedCornerShape(16.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = androidx.compose.ui.semantics.Role.Button) { showRegisteredTools = !showRegisteredTools },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Registered agent tools", color = Copy, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.heightIn(min = 44.dp))
                    Text("${ToolRegistry.all.size} registered contracts · access labels from the live registry", color = Muted, fontSize = 11.sp)
                }
                Text(if (showRegisteredTools) "HIDE" else "VIEW", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (showRegisteredTools) {
                Text("These are tool contracts, not separate app pages. Availability still depends on the current capability, permission and policy state.", color = Muted, fontSize = 11.sp)
                ToolRegistry.all.forEach { definition ->
                    val readOnly = definition.access == ToolAccess.READ
                    val badgeColor = if (readOnly) Silver else OrionUiPalette.warning
                    val badgeBackground = if (readOnly) PanelRaised else Panel
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(PanelRaised)
                            .border(1.dp, Hairline, RoundedCornerShape(11.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(definition.name, color = Copy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(definition.description, color = Muted, fontSize = 10.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            definition.access.name,
                            Modifier.clip(RoundedCornerShape(7.dp)).background(badgeBackground)
                                .border(1.dp, badgeColor.copy(alpha = .45f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 7.dp, vertical = 5.dp),
                            color = badgeColor, fontSize = 8.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(onOpenSettings: (String?) -> Unit, onOpenFeature: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        PageHeading("Settings", "Choose one settings area at a time. Each shortcut opens its own section.")
        Text("AI & MODELS", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("Providers & model selection", "Dedicated controls for API connections, chat model, vision model and fallback", Icons.Rounded.AutoAwesome) { onOpenSettings("providers") }
        Text("VOICE & INTERACTION", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("Voice, wake word & speech", "Dedicated voice page for microphone, speech and live-call controls", Icons.Rounded.GraphicEq) { onOpenSettings("voice") }
        ActionRow("Response style & character", "Dedicated character page for personality and response presentation", Icons.Rounded.SmartToy) { onOpenSettings("character") }
        Text("MEMORY & LEARNING", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("Memory & routines", "Review saved memory, routines and learning controls", Icons.Rounded.Memory) { onOpenSettings("memory") }
        ActionRow("Skill Studio", "Manage registered skills and reusable procedures", Icons.Rounded.AutoAwesome) { onOpenSettings("skills") }
        ActionRow("Knowledge base", "Import and manage local reference documents", Icons.Rounded.Hub) { onOpenSettings("knowledge") }
        Text("CONNECTED SERVICES", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("Integrations & MCP", "Telegram, MCP servers, connection checks and scopes", Icons.Rounded.Public) { onOpenSettings("integrations") }
        Text("DEVICE & PRIVACY", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("Permissions & device access", "Accessibility, microphone, notifications, keyboard and location access", Icons.Rounded.Shield) { onOpenSettings("permissions") }
        ActionRow("Orion health & updates", "Installed version, permission checks, diagnostics and release status", Icons.Rounded.Shield) { onOpenSettings("health") }
        Text("AUTOMATION & LOCAL TOOLS", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("Screen recording", "Recording controls and saved screen-capture settings", Icons.Rounded.Settings) { onOpenSettings("recording") }
        ActionRow("Browser & automation", "Browser handoff and assisted navigation settings", Icons.Rounded.Public) { onOpenSettings("browser") }
        ActionRow("Phone tools & diagnostics", "Network Radar, Game Sentinel, files and local device utilities", Icons.Rounded.Tune) { onOpenSettings("tools") }
        Text("SYSTEM", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        ActionRow("All settings & permissions", "Open the complete settings index and advanced configuration", Icons.Rounded.Settings) { onOpenSettings(null) }
    }
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("ORION  /  STUDIO", color = Silver, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Copy, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp)
        Text(subtitle, color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).pressScale(0.97f).clip(RoundedCornerShape(16.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = "$title. $subtitle"; role = androidx.compose.ui.semantics.Role.Button }
            .padding(vertical = 10.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).orionGlass(CircleShape, 2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Silver, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = Copy, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = "Open $title", tint = Muted, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun ActionTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Panel).border(1.dp, Color(0xFF383838).copy(alpha = .7f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(PanelRaised).border(1.dp, Color(0xFF383838).copy(alpha = .65f), RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Silver, modifier = Modifier.size(20.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = Copy, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun MiniTile(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(11.dp)).background(Panel).border(1.dp, Color(0xFF383838).copy(alpha = .72f), RoundedCornerShape(11.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(icon, null, tint = Silver, modifier = Modifier.size(21.dp))
        Text(title, color = Copy, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

