package com.phoneai.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val EngineInk = Color(0xFF080808)
private val EnginePanel = Color(0xFF151515)
private val EngineRaised = Color(0xFF202020)
private val EngineLine = Color(0x10FFFFFF)
private val EngineWhite = Color(0xFFF4F5F6)
private val EngineSilver = Color(0xFFBFC5CC)
private val EngineMuted = Color(0xFF9A9DA1)
private val EngineAccent = EngineSilver

@Composable
internal fun SoulEngineComposeScreen(
    status: String,
    metrics: String,
    selfTest: String,
    goal: String,
    mode: SoulEngineState.Mode,
    onSaveGoal: (String, SoulEngineState.Mode) -> Unit,
    onRunGoal: (String) -> Unit,
    onRefresh: () -> Unit,
    onSelfTest: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenWatcher: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenTrading: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCapabilityReport: () -> Unit,
    onOpenTeach: () -> Unit,
    masterPowerEnabled: Boolean,
    onMasterPowerChange: (Boolean) -> Unit,
    coreEnabled: Boolean,
    onCoreEnabledChange: (Boolean) -> Unit,
    onOpenExtensions: () -> Unit,
    proposals: List<SoulEngineState.Proposal>,
    onReviewProposal: (String, SoulEngineState.ProposalStatus, String?) -> Unit
) {
    var editingProposal by remember { mutableStateOf<SoulEngineState.Proposal?>(null) }
    var editedTitle by remember { mutableStateOf("") }
    var goalDraft by remember(goal) { mutableStateOf(goal) }
    var selectedMode by remember(mode) { mutableStateOf(mode) }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = EngineSilver,
        onPrimary = EngineInk,
        background = EngineInk,
        surface = EnginePanel,
        onSurface = EngineWhite,
        secondary = EngineSilver
    )) { OrionType {
        Surface(Modifier.fillMaxSize(), color = EngineInk) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.size(43.dp).clip(RoundedCornerShape(14.dp))
                            .background(EnginePanel).border(1.dp, EngineLine, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Hub, null, tint = EngineSilver, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("ORION / SOUL ENGINE", color = EngineWhite, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                        Text("COMMAND CENTER", color = EngineMuted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Rounded.Settings, "Settings",
                        tint = EngineMuted,
                        modifier = Modifier.clip(CircleShape).clickable(onClick = onOpenSettings).padding(9.dp).size(21.dp)
                    )
                }

                EngineCoreToggle(coreEnabled, onCoreEnabledChange)

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(EnginePanel).border(1.dp, EngineLine, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionTitle("ORION MASTER POWER", if (masterPowerEnabled) "Brain enabled · owner-controlled shutdown" else "Brain shut down · no background execution")
                    EngineButton(
                        if (masterPowerEnabled) "SHUT DOWN ORION" else "START ORION",
                        if (masterPowerEnabled) Icons.Rounded.Shield else Icons.Rounded.Bolt,
                        Modifier.fillMaxWidth()
                    ) { onMasterPowerChange(!masterPowerEnabled) }
                    Text(
                        if (masterPowerEnabled)
                            "Stops the central runtime, watcher, wake listening and queued background recovery. Your Android accessibility permission remains installed; Orion will not execute tools while power is off."
                        else
                            "Starts the central runtime again. A deliberate shutdown stays off across app relaunches until you press Start.",
                        color = EngineMuted, fontSize = 10.sp, lineHeight = 15.sp
                    )
                }

                SecondBrainPanel()

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(EnginePanel)
                        .border(1.dp, EngineLine, RoundedCornerShape(18.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    SectionTitle("SOUL CONFIGURATION", "Change Orion's active objective and interaction mode")
                    OutlinedTextField(
                        value = goalDraft,
                        onValueChange = { goalDraft = it.take(180) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Current goal") },
                        placeholder = { Text("What should Orion focus on?") },
                        singleLine = false,
                        minLines = 2,
                        textStyle = androidx.compose.ui.text.TextStyle(color = EngineWhite, fontSize = 12.sp)
                    )
                    Text("INTERACTION MODE", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineButton(if (selectedMode == SoulEngineState.Mode.TALK) "✓ TALK" else "TALK", Icons.Rounded.ChatBubbleOutline, Modifier.weight(1f)) {
                            selectedMode = SoulEngineState.Mode.TALK
                        }
                        EngineButton(if (selectedMode == SoulEngineState.Mode.COMMAND) "✓ COMMAND" else "COMMAND", Icons.Rounded.TaskAlt, Modifier.weight(1f)) {
                            selectedMode = SoulEngineState.Mode.COMMAND
                        }
                    }
                    Text(
                        if (selectedMode == SoulEngineState.Mode.TALK) "Talk prioritizes conversation and explanation. It does not disable approved tools." else "Command prioritizes explicit task execution. Existing policy gates and confirmations still apply.",
                        color = EngineMuted, fontSize = 10.sp, lineHeight = 15.sp
                    )
                    EngineButton("Save Soul configuration", Icons.Rounded.CheckCircle, Modifier.fillMaxWidth()) {
                        onSaveGoal(goalDraft, selectedMode)
                    }
                    EngineButton("Run objective now · Command", Icons.Rounded.Bolt, Modifier.fillMaxWidth()) {
                        onRunGoal(goalDraft)
                    }
                    Text(
                        "Saving changes the stored objective only. Run objective now sends it to Orion's Command agent for execution and outcome verification. Background execution requires a separately configured schedule.",
                        color = EngineMuted, fontSize = 10.sp, lineHeight = 15.sp
                    )
                }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(EnginePanel).border(1.dp, EngineLine, RoundedCornerShape(24.dp))
                        .padding(17.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("SYSTEM OVERVIEW", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.3.sp)
                            Text(status.substringBefore(" · ").uppercase(), color = if (status.startsWith("READY")) EngineSilver else Color(0xFFE2B97F), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.clip(CircleShape).background(EngineRaised).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text("LOCAL STATE", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    NeuralNetworkMark(Modifier.fillMaxWidth().height(124.dp))
                    Text(
                        "One coordination layer. Real tools. Verified outcomes.",
                        color = EngineWhite, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp
                    )
                    Text(
                        "Orion routes requests to chat, phone actions, memory and workflows. Status below comes from the app's local state—not decorative readiness claims.",
                        color = EngineMuted, fontSize = 12.sp, lineHeight = 18.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineButton("Refresh status", Icons.Rounded.Refresh, Modifier.weight(1f), onRefresh)
                        EngineButton("Run self-test", Icons.Rounded.CheckCircle, Modifier.weight(1f), onSelfTest)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("WHAT ORION DID ON HIS OWN", "Between your chats · real events, newest first")
                    val ctx = LocalContext.current
                    val own = remember(status, metrics) { OrionOwnLog.recent(ctx, 12) }
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(EnginePanel)
                            .border(1.dp, EngineLine, RoundedCornerShape(18.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (own.isEmpty()) Text("Nothing yet. When Orion speaks first, keeps a memory, learns a skill or corrects himself, it shows here.", color = EngineMuted, fontSize = 12.sp, lineHeight = 18.sp)
                        else own.forEach { Text(it, color = EngineWhite, fontSize = 12.sp, lineHeight = 17.sp) }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("LIVE CAPABILITY SNAPSHOT", "From Orion's local registries and stores")
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(EnginePanel)
                            .border(1.dp, EngineLine, RoundedCornerShape(18.dp)).padding(14.dp)
                    ) {
                        Text(metrics.ifBlank { "Checking local readiness…" }, color = EngineWhite, fontSize = 12.sp, lineHeight = 19.sp)
                        if (selfTest.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text("SELF-TEST", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text(selfTest, color = EngineSilver, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("LEARNING PROPOSALS", "Evidence-backed suggestions · nothing changes without review")
                    val pending = proposals.filter { it.status == SoulEngineState.ProposalStatus.PENDING }
                    if (pending.isEmpty()) {
                        Text("No proposals waiting. Verified multi-step tasks may create a candidate when route learning is enabled.", color = EngineMuted, fontSize = 12.sp, lineHeight = 18.sp)
                    } else {
                        pending.take(5).forEach { proposal ->
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(EnginePanel)
                                    .border(1.dp, EngineLine, RoundedCornerShape(16.dp)).padding(13.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(proposal.title, color = EngineWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(proposal.detail, color = EngineMuted, fontSize = 11.sp, lineHeight = 16.sp)
                                Text("Evidence: ${proposal.evidenceCount} · Type: ${proposal.kind.name.lowercase()}", color = EngineSilver, fontSize = 10.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { onReviewProposal(proposal.id, SoulEngineState.ProposalStatus.ACCEPTED, null) }) {
                                        Text("Accept", color = EngineWhite)
                                    }
                                    TextButton(onClick = { editingProposal = proposal; editedTitle = proposal.title }) {
                                        Text("Edit", color = EngineSilver)
                                    }
                                    TextButton(onClick = { onReviewProposal(proposal.id, SoulEngineState.ProposalStatus.REJECTED, null) }) {
                                        Text("Reject", color = EngineMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                if (editingProposal != null) {
                    AlertDialog(
                        onDismissRequest = { editingProposal = null },
                        title = { Text("Edit learning proposal", color = EngineWhite) },
                        text = {
                            OutlinedTextField(
                                value = editedTitle,
                                onValueChange = { editedTitle = it.take(180) },
                                label = { Text("Proposal title") },
                                singleLine = true
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                editingProposal?.let { onReviewProposal(it.id, SoulEngineState.ProposalStatus.EDITED, editedTitle) }
                                editingProposal = null
                            }) { Text("Save", color = EngineWhite) }
                        },
                        dismissButton = {
                            TextButton(onClick = { editingProposal = null }) { Text("Cancel", color = EngineMuted) }
                        },
                        containerColor = EnginePanel
                    )
                }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(EnginePanel)
                        .border(1.dp, EngineLine, RoundedCornerShape(18.dp)).padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionTitle("WHAT THE SOUL ENGINE CAN DO", "Available local workflows, surfaced in one place")
                    Text(
                        "• Audit registered tools, enabled capability packs and current blockers\n" +
                            "• Check accessibility and active-window screen-perception readiness\n" +
                            "• Review evidence-backed learning proposals before accepting or rejecting them\n" +
                            "• Review or pause memory suggestions; saved memories remain under your control\n" +
                            "• Manage read-only schedules and inspect their last outcomes and failures\n" +
                            "• Run dry-run probes, inspect composition drafts and coordinate bounded local subagents\n" +
                            "• Open the capability report to see setup requirements and limitations",
                        color = EngineSilver, fontSize = 11.sp, lineHeight = 17.sp
                    )
                    Text(
                        "The watcher diagnoses and proposes. It does not silently grant Android permissions, rewrite app code, or claim a repair without verification.",
                        color = EngineMuted, fontSize = 10.sp, lineHeight = 15.sp
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("SOUL ENGINE WATCHER", "Inspect, diagnose and verify the engine directly")
                    EngineWorkspace("Soul Engine Watcher", "Talk to the watcher · run checks · inspect findings and outcomes", Icons.Rounded.Hub, onOpenWatcher)

                    SectionTitle("WORKSPACES", "Open a connected destination")
                    EngineWorkspace("Conversational Copilot", "Ask, reason, create and continue chat history", Icons.Rounded.ChatBubbleOutline, onOpenChat)
                    EngineWorkspace("Tasks & workflows", "Saved tasks, routines and recovery", Icons.Rounded.TaskAlt, onOpenTasks)
                    EngineWorkspace("Self-extension lab", "Create, test, approve and manage generated skills", Icons.Rounded.Hub, onOpenExtensions)
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineMiniWorkspace("Agents & skills", Icons.Rounded.AutoAwesome, Modifier.weight(1f), onOpenAgents)
                        EngineMiniWorkspace("Memory", Icons.Rounded.Memory, Modifier.weight(1f), onOpenMemory)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineMiniWorkspace("Trading desk", Icons.Rounded.Bolt, Modifier.weight(1f), onOpenTrading)
                        EngineMiniWorkspace("Browser & research", Icons.Rounded.Public, Modifier.weight(1f), onOpenBrowser)
                    }
                    EngineWorkspace("Teach Orion", "Record a correction or reusable workflow", Icons.Rounded.Tune, onOpenTeach)
                    EngineWorkspace("Capability report", "Inspect readiness and evidence", Icons.Rounded.Shield, onOpenCapabilityReport)
                }

                Text(
                    "OPERATING RULE  •  A saved key is not a verified connection. A queued task is not proof of execution. Sensitive actions still require approval.",
                    color = EngineMuted, fontSize = 10.sp, lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 3.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    } }
}

@Composable
private fun NeuralNetworkMark(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "soul-engine-motion")
    val pulse by transition.animateFloat(initialValue = 0.35f, targetValue = 1f, animationSpec = infiniteRepeatable(animation = tween(1800, easing = LinearEasing), repeatMode = RepeatMode.Reverse), label = "pulse")
    val travel by transition.animateFloat(initialValue = 0f, targetValue = 1f, animationSpec = infiniteRepeatable(animation = tween(4200, easing = LinearEasing), repeatMode = RepeatMode.Restart), label = "travel")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val points = listOf(
            Offset(w * .10f, h * .56f), Offset(w * .20f, h * .28f),
            Offset(w * .28f, h * .72f), Offset(w * .38f, h * .43f),
            Offset(w * .48f, h * .18f), Offset(w * .52f, h * .70f),
            Offset(w * .63f, h * .40f), Offset(w * .73f, h * .22f),
            Offset(w * .79f, h * .66f), Offset(w * .91f, h * .45f)
        )
        val links = listOf(0 to 1, 0 to 2, 1 to 3, 2 to 3, 3 to 4, 3 to 5, 4 to 6, 5 to 6, 6 to 7, 6 to 8, 7 to 9, 8 to 9, 1 to 4, 2 to 5)
        links.forEach { (a, b) ->
            drawLine(EngineAccent.copy(alpha = .45f), points[a], points[b], strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
        }
        points.forEachIndexed { i, point ->
            val radius = if (i == 6) 5.5.dp.toPx() else if (i % 3 == 0) 3.4.dp.toPx() else 2.5.dp.toPx()
            drawCircle(if (i == 6) EngineAccent else EngineSilver, radius, point)
            if (i == 6) drawCircle(EngineAccent.copy(alpha = .12f + pulse * .12f), radius * (2.5f + pulse), point)
        }
        val segment = travel * (points.size - 1)
        val from = segment.toInt().coerceIn(0, points.lastIndex)
        val to = (from + 1).coerceAtMost(points.lastIndex)
        val fraction = segment - from
        val moving = Offset(points[from].x + (points[to].x - points[from].x) * fraction, points[from].y + (points[to].y - points[from].y) * fraction)
        drawCircle(EngineAccent.copy(alpha = .14f), 12.dp.toPx() * pulse, moving)
        drawCircle(EngineWhite, 3.3.dp.toPx(), moving)
        drawLine(EngineLine, Offset(w * .04f, h * .92f), Offset(w * .96f, h * .92f), strokeWidth = 1.dp.toPx())
    }
}

@Composable
private fun EngineCoreToggle(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(EnginePanel)
            .border(1.dp, if (enabled) EngineAccent.copy(alpha = .65f) else EngineLine, RoundedCornerShape(18.dp))
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (enabled) EngineAccent else EngineMuted))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (enabled) "SOUL ENGINE ACTIVE" else "SOUL ENGINE PAUSED", color = EngineWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp)
            Text(if (enabled) "Core tools are available under their individual policies" else "Core tools are paused; other Android features remain separate", color = EngineMuted, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Switch(checked = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = EngineWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(subtitle, color = EngineMuted, fontSize = 11.sp)
    }
}

@Composable
private fun EngineButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(13.dp)).background(EngineRaised)
            .border(1.dp, EngineLine, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = EngineSilver, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(7.dp))
        Text(label, color = EngineWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EngineWorkspace(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(EnginePanel)
            .border(1.dp, EngineLine, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(EngineRaised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = EngineSilver, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = EngineWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = EngineMuted, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = EngineMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun EngineMiniWorkspace(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(EnginePanel)
            .border(1.dp, EngineLine, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        Icon(icon, null, tint = EngineSilver, modifier = Modifier.size(21.dp))
        Text(title, color = EngineWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


@Composable
private fun SecondBrainPanel() {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var brainOn by remember { mutableStateOf(Prefs.watcherBrain(ctx)) }
    var job by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    val waiting = remember(tick) { runCatching { OrionSecondBrain.listing(ctx) }.getOrDefault("could not read") }
    val score = remember(tick) { runCatching { OrionWatcherScore.summary(ctx) }.getOrDefault("") }
    val notes = remember(tick) { runCatching { OrionWatcherMemory.all(ctx).takeLast(4).reversed() }.getOrDefault(emptyList()) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(EnginePanel)
            .border(1.dp, EngineLine, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        SectionTitle("SECOND BRAIN · SOUL WATCHER", "What it sees waiting, what it did, and whether it worked")
        Text("WAITING NOW", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(waiting, color = EngineWhite, fontSize = 12.sp, lineHeight = 17.sp)
        Text("SCORECARD", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(score, color = EngineWhite, fontSize = 12.sp)
        Text("WHAT IT REMEMBERS", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (notes.isEmpty()) Text("Nothing yet. It writes here after it looks into something.", color = EngineMuted, fontSize = 11.sp)
        notes.forEach { Text(it.kind + " · " + it.text.take(140), color = EngineWhite, fontSize = 11.sp, lineHeight = 15.sp) }
        Text("WHAT ORION KNOWS ABOUT YOU, AND HIS OWN VIEWS", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        val portrait = remember(tick) { runCatching { OrionPortrait.all(ctx).reversed() }.getOrDefault(emptyList()) }
        if (portrait.isEmpty()) Text("Nothing yet. It fills in as you talk.", color = EngineMuted, fontSize = 11.sp)
        portrait.forEach { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.kind + " · " + entry.text, color = EngineWhite, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
                Text("Remove", color = EngineMuted, fontSize = 10.sp, modifier = Modifier.clickable { OrionPortrait.remove(ctx, entry.id); tick++ }.padding(8.dp))
            }
        }
        Text("MOMENTS YOU SHARE", color = EngineMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        val moments = remember(tick) { runCatching { OrionMoments.all(ctx).takeLast(6).reversed() }.getOrDefault(emptyList()) }
        if (moments.isEmpty()) Text("Nothing yet. A win you say out loud lands here.", color = EngineMuted, fontSize = 11.sp)
        moments.forEach { moment ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(moment.text, color = EngineWhite, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
                Text("Remove", color = EngineMuted, fontSize = 10.sp, modifier = Modifier.clickable { OrionMoments.remove(ctx, moment.id); tick++ }.padding(8.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Thinks and acts on its own", color = EngineWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("Starts a real worker on CI failures, faults and a periodic sweep", color = EngineMuted, fontSize = 10.sp)
            }
            Switch(checked = brainOn, onCheckedChange = { brainOn = it; Prefs.setWatcherBrain(ctx, it) })
        }
        OutlinedTextField(
            value = job, onValueChange = { job = it.take(240) }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Give the watcher a job") }, minLines = 2,
            textStyle = androidx.compose.ui.text.TextStyle(color = EngineWhite, fontSize = 12.sp)
        )
        EngineButton("Assign to watcher", Icons.Rounded.Bolt, Modifier.fillMaxWidth()) {
            reply = OrionWatcherBrain.assign(ctx, job); if (!reply.startsWith("an assignment")) job = ""; tick++
        }
        if (reply.isNotBlank()) Text(reply, color = EngineMuted, fontSize = 11.sp)
        EngineButton("Open Library · what Orion built", Icons.Rounded.Memory, Modifier.fillMaxWidth()) {
            ctx.startActivity(android.content.Intent(ctx, OrionLibraryActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        EngineButton("Refresh", Icons.Rounded.Refresh, Modifier.fillMaxWidth()) { tick++ }
    }
}
