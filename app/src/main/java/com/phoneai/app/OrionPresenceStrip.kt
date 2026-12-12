package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/** Pure: the live world as short chips, so the owner always sees what Orion sees without opening anything. */
internal object OrionPresenceChips {
    fun from(world: JSONObject?): List<String> {
        if (world == null) return emptyList()
        val out = ArrayList<String>()
        world.optJSONObject("run")?.let { r ->
            val steps = r.optInt("steps"); val failed = r.optInt("failed")
            if (steps > 0) out += if (failed > 0) "$steps steps · $failed failed" else "$steps steps"
        }
        world.optString("network").takeIf { it.isNotBlank() }?.let { out += it }
        world.optJSONObject("battery")?.let { b ->
            val p = b.optInt("percent", -1)
            if (p >= 0) out += "$p%" + if (b.optBoolean("charging")) " ⚡" else ""
        }
        world.optJSONObject("tools")?.let { out += "${it.optInt("implemented")} tools" }
        world.optJSONObject("forge")?.optInt("own_tools")?.takeIf { it > 0 }?.let { out += "$it self-built" }
        world.optJSONObject("workers")?.optInt("running")?.takeIf { it > 0 }?.let { out += "$it workers" }
        world.optJSONObject("agents")?.optJSONObject("workers")?.optInt("running")?.takeIf { it > 0 }?.let { out += "$it workers" }
        return out.distinct()
    }
}

/**
 * Always-visible presence under the top bar: the orb, one live line about what Orion is doing right now, and the
 * world chips. Tapping opens the full environment HUD. Nothing here is scripted — it renders live state.
 */
@Composable
internal fun OrionPresenceStrip(line: String, busy: Boolean, onOpenWorld: () -> Unit, mode: OrbView.Mode = if (busy) OrbView.Mode.THINKING else OrbView.Mode.IDLE) {
    val context = LocalContext.current
    var chips by remember { mutableStateOf<List<String>>(emptyList()) }
    var feel by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            chips = runCatching { OrionPresenceChips.from(OrionWorldState.build(context)) }.getOrDefault(emptyList())
            feel = runCatching { OrionInnerLife.mood(context).label }.getOrDefault("")
            kotlinx.coroutines.delay(3000L)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenWorld).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OrionOrb(Modifier.size(30.dp), busy = busy, mode = mode)
        Column(Modifier.weight(1f)) {
            Text(if (busy && feel.isNotBlank()) "Orion · $feel" else line, color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (chips.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach { Text(it.uppercase(), color = OrionUiPalette.muted, fontSize = 9.sp, letterSpacing = 0.8.sp, maxLines = 1) }
                }
            }
        }
    }
}
