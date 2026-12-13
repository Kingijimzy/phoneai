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
 * Always-visible presence under the top bar: the orb and one calm line about what Orion is doing right now.
 * Tapping opens the full environment HUD. Nothing here is scripted — it renders live state.
 * Borderless on purpose: the transcript is the surface, not a stack of cards.
 */
@Composable
internal fun OrionPresenceStrip(line: String, busy: Boolean, onOpenWorld: () -> Unit) {
    val context = LocalContext.current
    var chips by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        while (true) {
            chips = runCatching { OrionPresenceChips.from(OrionWorldState.build(context)) }.getOrDefault(emptyList())
            kotlinx.coroutines.delay(3000L)
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onOpenWorld)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        OrionOrb(Modifier.size(26.dp), busy = busy)
        Column(Modifier.weight(1f)) {
            Text(line, color = OrionUiPalette.secondaryText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (chips.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    chips.forEach { Text(it.uppercase(), color = OrionUiPalette.muted.copy(alpha = .75f), fontSize = 9.sp, letterSpacing = 1.sp, maxLines = 1) }
                }
            }
        }
    }
}
