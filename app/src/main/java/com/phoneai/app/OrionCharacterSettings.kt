package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt

/** Everything about her body in one page: show or close her, float over apps, framing, size, a motion test, her model. */
@Composable
internal fun OrionCharacterSettings(onDismiss: () -> Unit, onPickModel: () -> Unit) {
    val ctx = LocalContext.current
    OrionAppearance.ensure(ctx)
    val maxDp = (ctx.resources.displayMetrics.widthPixels / ctx.resources.displayMetrics.density).coerceIn(200f, 800f)
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = OrionUiPalette.panel) {
            Column(
                Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Her body", color = OrionUiPalette.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                SettingSwitch("Show the character instead of the orb", OrionAppearance.character) { OrionAppearance.setCharacter(ctx, it) }
                SettingSwitch("Float over other apps", OrionAppearance.floating) { OrionAppearance.setFloating(ctx, it) }
                if (OrionAppearance.floating && PhoneAiService.instance == null) Text("Floating needs the Orion accessibility service switched on in Android settings.", color = OrionUiPalette.warning, fontSize = 12.sp)

                SettingLabel("Framing")
                val names = mapOf("full" to "Full body", "bust" to "Bust", "face" to "Face", "wide" to "Wide")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrionAppearance.frames.forEach { f ->
                        SettingChip(names[f] ?: f, OrionAppearance.frame == f) { OrionAppearance.setFrame(ctx, f) }
                    }
                }

                SettingLabel("Size  ${OrionAppearance.widthDp} dp")
                Slider(
                    value = OrionAppearance.widthDp.toFloat(),
                    onValueChange = { OrionAppearance.setWidthLive(it.roundToInt()); OrionSystemOverlay.relayout() },
                    onValueChangeFinished = { OrionAppearance.persist(ctx) },
                    valueRange = 48f..maxDp
                )

                SettingLabel("Try a motion")
                listOf(listOf("wave", "laugh", "think", "dance"), listOf("hair", "celebrate", "shy", "bow"), listOf("stretch", "clap", "lookAround", "walk"), listOf("yawn", "giggle", "tilt", "point")).forEach { row ->
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m -> SettingChip(m, false) { OrionCharacterBus.play(m, 0f) } }
                    }
                }

                TextButton(onClick = { OrionAppearance.reset(ctx) }) { Text("Reset place and size", color = OrionUiPalette.accent) }
                TextButton(onClick = onPickModel) { Text("Use my own model (.vrm)", color = OrionUiPalette.accent) }
                if (OrionAppearance.hasOwnModel(ctx)) {
                    TextButton(onClick = { OrionAppearance.useDefaultModel(ctx) }) { Text("Back to the default model", color = OrionUiPalette.accent) }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Done", color = OrionUiPalette.text) }
            }
        }
    }
}

@Composable
private fun SettingLabel(text: String) = Text(text, color = OrionUiPalette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)

@Composable
private fun SettingSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = OrionUiPalette.text, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) OrionUiPalette.accent.copy(alpha = 0.24f) else OrionUiPalette.raised)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(label, color = OrionUiPalette.text, fontSize = 13.sp) }
}
