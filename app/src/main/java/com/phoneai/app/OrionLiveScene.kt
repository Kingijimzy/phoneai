package com.phoneai.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** What kind of work a step is, so the live card can show it instead of raw text. Pure, so it is testable. */
internal object OrionLiveScene {
    enum class Kind { SEARCH, READ, FILES, SHELL, THINK }
    data class Scene(val kind: Kind, val verb: String, val chips: List<String>)

    private val URL_HOST = Regex("https?://([A-Za-z0-9.-]+)")
    private val QUERY = Regex("\"(?:query|q|url)\"\\s*:\\s*\"([^\"]{1,80})")
    private val PATH = Regex("\"(?:path|file|filename)\"\\s*:\\s*\"([^\"]{1,80})")
    private val COMMAND = Regex("\"(?:command|cmd)\"\\s*:\\s*\"([^\"]{1,80})")

    fun of(step: OrionRunLog.Step): Scene {
        val t = step.tool.lowercase()
        val hosts = URL_HOST.findAll(step.output).map { it.groupValues[1].removePrefix("www.") }.distinct().take(4).toList()
        return when {
            "search" in t -> Scene(Kind.SEARCH, "Searching", listOfNotNull(QUERY.find(step.args)?.groupValues?.get(1)) + hosts)
            "fetch" in t || "browser" in t || "research" in t || "web" in t ->
                Scene(Kind.READ, "Reading", listOfNotNull(QUERY.find(step.args)?.groupValues?.get(1)?.removePrefix("https://")) + hosts)
            "file" in t || "workspace" in t || "read" in t || "write" in t || "edit" in t ->
                Scene(Kind.FILES, "Working in files", listOfNotNull(PATH.find(step.args)?.groupValues?.get(1)?.substringAfterLast('/')))
            "shell" in t || "bash" in t || "run" in t || "job" in t || "command" in t ->
                Scene(Kind.SHELL, "Running", listOfNotNull(COMMAND.find(step.args)?.groupValues?.get(1)))
            else -> Scene(Kind.THINK, "Working", emptyList())
        }
    }
}

/** A light animated picture of the work: a core with orbiting nodes while it runs. One transition, drawn on a single canvas. */
@Composable
internal fun OrionSceneView(scene: OrionLiveScene.Scene, running: Boolean, modifier: Modifier = Modifier) {
    val accent = OrionUiPalette.accent
    val muted = OrionUiPalette.muted
    val t = rememberInfiniteTransition(label = "scene")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (running) 6000 else 60000, easing = LinearEasing)), label = "spin")
    val ping by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "ping")
    val nodes = when (scene.kind) {
        OrionLiveScene.Kind.SEARCH -> 5
        OrionLiveScene.Kind.READ -> 3
        OrionLiveScene.Kind.FILES -> 4
        OrionLiveScene.Kind.SHELL -> 2
        OrionLiveScene.Kind.THINK -> 6
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(60.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.height * 0.36f
            drawCircle(accent.copy(alpha = 0.10f), r * (0.6f + 0.9f * ping) , c)
            drawCircle(accent, 5.dp.toPx(), c)
            for (i in 0 until nodes) {
                val a = Math.toRadians((spin + i * 360.0 / nodes))
                val p = Offset(c.x + (r * 1.6f) * cos(a).toFloat(), c.y + r * sin(a).toFloat())
                drawLine(accent.copy(alpha = 0.25f), c, p, 1.dp.toPx())
                drawCircle(if (running) accent else muted, 3.dp.toPx(), p)
            }
        }
        Text(scene.verb, color = OrionUiPalette.secondaryText, fontSize = 10.sp)
        scene.chips.take(3).forEach {
            Row(Modifier.fillMaxWidth().background(OrionUiPalette.background, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text(it, color = OrionUiPalette.text.copy(alpha = .85f), fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
