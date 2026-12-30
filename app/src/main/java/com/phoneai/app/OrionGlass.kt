package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * The V2 surfaces: tinted glass with a hairline that catches light at the top edge, over a ground that glows with what Orion is doing.
 * [level] 1 is a card resting in the chat, 2 is floating chrome (header, composer), 3 is a menu or sheet over text.
 * The tint comes from the chosen theme's accent, so every theme keeps its own colour.
 */
internal fun Modifier.orionGlass(shape: Shape, level: Int = 1): Modifier {
    val tint = lerp(Color.White, OrionUiPalette.accent, .55f)
    val base = if (level >= 3) OrionUiPalette.panel else OrionUiPalette.raised
    val lift = when (level) { 1 -> .07f; 2 -> .10f; else -> .08f }
    val top = tint.copy(alpha = lift).compositeOver(base).copy(alpha = when (level) { 1 -> .60f; 2 -> .82f; else -> .97f })
    val bottom = tint.copy(alpha = .025f).compositeOver(base).copy(alpha = when (level) { 1 -> .44f; 2 -> .74f; else -> .95f })
    return this.clip(shape)
        .background(Brush.verticalGradient(listOf(top, bottom)), shape)
        .border(0.7.dp, Brush.verticalGradient(listOf(tint.copy(alpha = if (level >= 2) .34f else .24f), tint.copy(alpha = .06f))), shape)
}

/** Two soft lights behind the glass: the upper one takes the colour of his state, the lower one stays cool. */
internal fun Modifier.orionAmbient(state: Color): Modifier = drawBehind {
    fun glow(color: Color, center: Offset, radius: Float) =
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
    glow(state.copy(alpha = .20f), Offset(size.width * .08f, size.height * .04f), size.width * .95f)
    glow(Color(0xFF9B91F2).copy(alpha = .11f), Offset(size.width * 1.05f, size.height * .80f), size.width * .90f)
}

/** The light for each state, in the same colours as his orb and status dot. */
internal fun orionMoodLight(mode: OrbView.Mode, busy: Boolean): Color = when (mode) {
    OrbView.Mode.ERROR -> Color(0xFFFF7777)
    OrbView.Mode.WAITING_APPROVAL -> Color(0xFFFFC857)
    OrbView.Mode.ACTING -> Color(0xFFFFB86B)
    OrbView.Mode.LISTENING -> Color(0xFF62CBE8)
    OrbView.Mode.SPEAKING -> Color(0xFF62D6C5)
    OrbView.Mode.THINKING -> Color(0xFF9B91F2)
    OrbView.Mode.IDLE -> if (busy) Color(0xFF9B91F2) else OrionUiPalette.accent
}
