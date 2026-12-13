package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Orion's visual system, in one place.
 *
 * The app already uses the right palette (Theme: graphite, silver, near-black) but each screen
 * re-invents its own card, border and header. This is the shared vocabulary: a glass surface for
 * layered content, a compact execution HUD that reports what the agent is actually doing, and one
 * section header. Everything is achromatic except state colours, which means something.
 */
internal object OrionDesign {
    val HAIRLINE = 1.dp
    val PANEL_RADIUS = 18.dp
    val PILL_RADIUS = 999.dp
    val GAP_XS = 6.dp
    val GAP_S = 10.dp
    val GAP_M = 16.dp
    val GAP_L = 24.dp

    const val ALPHA_GLASS = 0.72f
    const val ALPHA_GLASS_STRONG = 0.86f
}

/** A graphite "glass" surface: translucent panel, hairline top-lit border, soft radius. */
@Composable
internal fun OrionGlassPanel(
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(OrionDesign.PANEL_RADIUS)
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(Theme.PANEL2).copy(alpha = if (strong) OrionDesign.ALPHA_GLASS_STRONG else OrionDesign.ALPHA_GLASS),
                        Color(Theme.PANEL).copy(alpha = OrionDesign.ALPHA_GLASS)
                    )
                )
            )
            .border(
                OrionDesign.HAIRLINE,
                Brush.verticalGradient(listOf(Color(Theme.LINE_STRONG), Color(Theme.LINE).copy(alpha = 0.35f))),
                shape
            )
            .padding(OrionDesign.GAP_M)
    ) { content() }
}

/** A status chip: dot + short label. Used for presence, provider and runtime state. */
@Composable
internal fun OrionStatusChip(label: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(OrionDesign.PILL_RADIUS))
            .background(Color(Theme.PANEL2).copy(alpha = 0.9f))
            .border(OrionDesign.HAIRLINE, Color(Theme.LINE), RoundedCornerShape(OrionDesign.PILL_RADIUS))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color(Theme.TEXT_SECONDARY), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

/** Section header with an optical hierarchy: title, then a quieter subtitle. */
@Composable
internal fun OrionSectionHeader(title: String, subtitle: String = "", modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(title, color = Color(Theme.TEXT), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = Color(Theme.MUTED), fontSize = 11.sp)
        }
    }
}

/**
 * The execution HUD: what Orion is doing right now, in one line, with a truthful phase colour.
 * It never shows a spinner for work that is not running — [OrionHudState.phase] comes from the
 * runtime, not from a timer.
 */
@Composable
internal fun OrionExecutionHud(state: OrionHudState, modifier: Modifier = Modifier) {
    if (state.phase == OrionHudState.Phase.IDLE) return
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OrionDesign.PANEL_RADIUS))
            .background(Color(Theme.PANEL).copy(alpha = OrionDesign.ALPHA_GLASS))
            .border(OrionDesign.HAIRLINE, Color(state.accent()).copy(alpha = 0.45f), RoundedCornerShape(OrionDesign.PANEL_RADIUS))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OrionDesign.GAP_S)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(state.accent())))
        Column(Modifier.weight(1f)) {
            Text(state.label, color = Color(Theme.TEXT), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (state.detail.isNotBlank()) {
                Text(state.detail, color = Color(Theme.MUTED), fontSize = 11.sp)
            }
        }
        if (state.elapsedMs > 0) {
            Text(state.elapsedLabel(), color = Color(Theme.MUTED), fontSize = 11.sp)
        }
    }
}

/** Pure view-model for the HUD, so its wording and colour can be tested without a device. */
internal data class OrionHudState(
    val phase: Phase,
    val label: String,
    val detail: String = "",
    val toolCalls: Int = 0,
    val elapsedMs: Long = 0L
) {
    enum class Phase { IDLE, THINKING, ACTING, VERIFYING, WAITING_APPROVAL, DONE, FAILED }

    fun accent(): Int = when (phase) {
        Phase.IDLE -> Theme.MUTED
        Phase.THINKING -> Theme.SILVER
        Phase.ACTING -> Theme.SILVER
        Phase.VERIFYING -> Theme.WARN
        Phase.WAITING_APPROVAL -> Theme.WARN
        Phase.DONE -> Theme.OK
        Phase.FAILED -> Theme.DANGER
    }

    fun elapsedLabel(): String = when {
        elapsedMs < 1_000 -> ""
        elapsedMs < 60_000 -> "${elapsedMs / 1_000}s"
        else -> "${elapsedMs / 60_000}m ${(elapsedMs % 60_000) / 1_000}s"
    }

    companion object {
        fun idle() = OrionHudState(Phase.IDLE, "")

        /** Map a runtime activity phase word onto the HUD. Unknown words are never shown as success. */
        fun from(phase: String, label: String, detail: String = "", toolCalls: Int = 0, elapsedMs: Long = 0L): OrionHudState {
            val p = when (phase.trim().lowercase()) {
                "", "idle", "done_nothing" -> Phase.IDLE
                "thinking", "planning", "reasoning" -> Phase.THINKING
                "acting", "running", "executing", "tool" -> Phase.ACTING
                "verifying", "checking" -> Phase.VERIFYING
                "waiting", "approval", "waiting_approval" -> Phase.WAITING_APPROVAL
                "done", "completed", "success" -> Phase.DONE
                "failed", "error", "cancelled" -> Phase.FAILED
                else -> Phase.ACTING
            }
            return OrionHudState(p, label, detail, toolCalls, elapsedMs)
        }
    }
}