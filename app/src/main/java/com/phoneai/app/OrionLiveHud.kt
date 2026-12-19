package com.phoneai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Pure: the world as orbiting nodes. Activity is 0..1 and comes only from what the world state reports. */
internal object OrionHudNodes {
    data class Node(val id: String, val label: String, val activity: Float, val line: String)

    fun from(w: JSONObject?): List<Node> {
        if (w == null) return emptyList()
        val agents = w.optJSONObject("agents")
        val workers = agents?.optJSONObject("workers")
        val running = workers?.optInt("running", 0) ?: 0
        val max = (workers?.optInt("max", 0) ?: 0).coerceAtLeast(1)
        val missions = w.optJSONObject("missions")
        val run = w.optJSONObject("run")
        val inFlight = ((run?.optInt("steps", 0) ?: 0) - (run?.optInt("finished", 0) ?: 0)).coerceAtLeast(0)
        val forge = w.optJSONObject("forge")?.optInt("own_tools", 0) ?: 0
        val net = w.optString("network")
        fun alive(s: String?) = if (s.isNullOrBlank()) 0f else 0.4f
        return listOf(
            Node("cerebro", "MEMORY", alive(agents?.optString("cerebro")), agents?.optString("cerebro").orEmpty()),
            Node("chronos", "TIME", alive(agents?.optString("chronos")), agents?.optString("chronos").orEmpty()),
            Node("prometheus", "GROWTH", alive(agents?.optString("prometheus")), agents?.optString("prometheus").orEmpty()),
            Node("workers", "SWARM", (running.toFloat() / max).coerceIn(0f, 1f), "$running of $max workers busy"),
            Node("mission", "MISSION", if ((missions?.optInt("active", 0) ?: 0) > 0) 1f else 0f, missions?.optString("objective").orEmpty()),
            Node("tools", "ACTION", if (inFlight > 0) 1f else 0f, "$inFlight in flight"),
            Node("forge", "FORGE", if (forge > 0) 0.6f else 0f, "$forge self-built"),
            Node("network", "LINK", when (net) { "offline", "" -> 0f; else -> 0.5f }, net)
        )
    }

    fun tint(id: String): Color = when (id) {
        "cerebro" -> Color(0xFF6FD6E8); "chronos" -> Color(0xFFB69CFF); "prometheus" -> Color(0xFFFFB454)
        "workers" -> Color(0xFF7BE0A0); "mission" -> Color(0xFFFF7A90); "tools" -> Color(0xFF6FD6E8)
        "forge" -> Color(0xFFFFD166); else -> Color(0xFF8FA8FF)
    }
}

@Composable
private fun OrionOrbitalMap(nodes: List<OrionHudNodes.Node>, busy: Boolean, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "hudMap")
    val phase by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "phase")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(46000, easing = LinearEasing)), label = "spin")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "pulse")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = min(size.width, size.height) * 0.40f
            val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 11f), phase * 32f)
            // Outer HUD rings that slowly rotate against each other.
            drawCircle(Color(0xFF6FD6E8).copy(alpha = 0.16f), r, c, style = Stroke(1.5f, pathEffect = dash))
            drawCircle(Color(0xFF6FD6E8).copy(alpha = 0.10f), r * 0.62f, c, style = Stroke(1f))
            val tick = Color(0xFF6FD6E8).copy(alpha = 0.28f)
            for (i in 0 until 36) {
                val a = Math.toRadians((spin + i * 10.0))
                val inner = if (i % 3 == 0) r * 1.04f else r * 1.07f
                drawLine(tick, Offset(c.x + cos(a).toFloat() * r * 1.10f, c.y + sin(a).toFloat() * r * 1.10f),
                    Offset(c.x + cos(a).toFloat() * inner, c.y + sin(a).toFloat() * inner), 1.2f)
            }
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 9.5f * density; typeface = android.graphics.Typeface.MONOSPACE; textAlign = android.graphics.Paint.Align.CENTER
            }
            nodes.forEachIndexed { i, n ->
                val tint = OrionHudNodes.tint(n.id)
                val a = Math.toRadians(-90.0 + i * 360.0 / nodes.size + sin(spin * 0.04 + i) * 3.0)
                val p = Offset(c.x + cos(a).toFloat() * r, c.y + sin(a).toFloat() * r)
                val lineAlpha = 0.10f + 0.35f * n.activity
                drawLine(tint.copy(alpha = lineAlpha), c, p, 1.2f)
                // Data packets travelling along the link: faster and brighter when the node is active.
                val speed = 0.5f + n.activity
                val t = ((phase * speed + i * 0.17f) % 1f)
                val dot = Offset(c.x + (p.x - c.x) * t, c.y + (p.y - c.y) * t)
                if (n.activity > 0f) drawCircle(tint.copy(alpha = 0.85f), 2.6f + 1.4f * n.activity, dot)
                if (n.activity > 0.01f) drawCircle(tint.copy(alpha = 0.10f + 0.20f * pulse * n.activity), 15f + 8f * n.activity * pulse, p)
                drawCircle(tint.copy(alpha = 0.25f + 0.75f * n.activity), 5.5f + 3f * n.activity, p)
                drawCircle(tint, 8f + 3f * n.activity, p, style = Stroke(1.4f))
                paint.color = android.graphics.Color.argb((140 + 115 * n.activity).toInt(), (tint.red * 255).toInt(), (tint.green * 255).toInt(), (tint.blue * 255).toInt())
                val ly = if (p.y < c.y) p.y - 18f * density / 2.6f else p.y + 26f * density / 2.6f
                drawIntoCanvas { it.nativeCanvas.drawText(n.label, p.x, ly, paint) }
            }
        }
        if (!OrionAppearance.character) OrionOrb(Modifier.size(96.dp), busy = busy)
    }
}

@Composable
private fun LiveTicker() {
    val steps = OrionRunLog.steps.takeLast(4).reversed()
    val pulse by rememberInfiniteTransition(label = "tick").animateFloat(0.35f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "p")
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("LIVE ACTIVITY", color = Color(0xFF6FD6E8), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        if (steps.isEmpty()) Text("Standing by. Nothing running.", color = OrionUiPalette.muted, fontSize = 11.sp)
        steps.forEach { s ->
            var seen by remember(s.id) { mutableStateOf(false) }
            LaunchedEffect(s.id) { seen = true }
            AnimatedVisibility(seen, enter = fadeIn(tween(240)) + slideInVertically(tween(240)) { -it / 2 }) {
                val tone = when (s.status) {
                    OrionRunLog.Status.RUNNING -> Color(0xFF6FD6E8); OrionRunLog.Status.DONE -> OrionUiPalette.success; else -> OrionUiPalette.danger
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(tone.copy(alpha = if (s.status == OrionRunLog.Status.RUNNING) pulse else 1f)))
                    Text(s.title, color = OrionUiPalette.text, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Text(OrionRunLog.durationLabel(OrionRunLog.durationMs(s, System.currentTimeMillis())), color = OrionUiPalette.muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun Vital(label: String, value: Int, suffix: String, tint: Color, modifier: Modifier = Modifier) {
    val shown by animateIntAsState(value, tween(700), label = label)
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(OrionUiPalette.raised).border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, color = tint, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Text("$shown$suffix", color = OrionUiPalette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

/** The command-centre HUD: orbiting world map with live data packets, vitals that count, a live activity feed. */
@Composable
internal fun OrionLiveHud(w: JSONObject?, busy: Boolean, onClose: () -> Unit, systems: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    var showSystems by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val nodes = OrionHudNodes.from(w)
    val battery = w?.optJSONObject("battery"); val pct = battery?.optInt("percent", -1) ?: -1; val charging = battery?.optBoolean("charging") == true
    val run = w?.optJSONObject("run")
    val glow by rememberInfiniteTransition(label = "frame").animateFloat(0.2f, 0.55f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "g")
    val batteryTint = when { pct in 0..19 && !charging -> OrionUiPalette.danger; pct in 20..39 && !charging -> OrionUiPalette.warning; else -> OrionUiPalette.success }
    AnimatedVisibility(shown, enter = fadeIn(tween(320)) + scaleIn(tween(360), initialScale = 0.92f)) {
        Column(
            Modifier.clip(RoundedCornerShape(20.dp)).background(OrionUiPalette.panel)
                .border(1.dp, Color(0xFF6FD6E8).copy(alpha = glow), RoundedCornerShape(20.dp))
                .heightIn(max = 680.dp).verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ORION · LIVE", color = Color(0xFF6FD6E8), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Text((if (busy) "ACTIVE" else "STANDING BY") + " · " + (w?.optJSONObject("time")?.optString("iso").orEmpty().drop(11).take(5)),
                        color = OrionUiPalette.secondaryText, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                Text("CLOSE", color = OrionUiPalette.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                    modifier = Modifier.clickable { onClose() }.padding(6.dp))
            }
            OrionOrbitalMap(nodes, busy, Modifier.fillMaxWidth().height(290.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Vital("POWER", pct.coerceAtLeast(0), "%", batteryTint, Modifier.weight(1f))
                Vital("STEPS", run?.optInt("steps", 0) ?: 0, "", Color(0xFF6FD6E8), Modifier.weight(1f))
                Vital("FAILED", run?.optInt("failed", 0) ?: 0, "", if ((run?.optInt("failed", 0) ?: 0) > 0) OrionUiPalette.danger else OrionUiPalette.muted, Modifier.weight(1f))
                Vital("TOOLS", w?.optJSONObject("tools")?.optInt("implemented", 0) ?: 0, "", Color(0xFFFFD166), Modifier.weight(1f))
            }
            LiveTicker()
            Text(if (showSystems) "HIDE SYSTEMS" else "SYSTEMS · SELF-TEST · POWER", color = OrionUiPalette.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                modifier = Modifier.clickable { showSystems = !showSystems }.padding(vertical = 4.dp))
            AnimatedVisibility(showSystems, enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 4 }) { systems() }
        }
    }
}
