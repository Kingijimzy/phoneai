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
import androidx.compose.ui.unit.dp

/**
 * The V2 surfaces: tinted glass with a hairline that catches light at the top edge, over a ground that glows with what Orion is doing.
 * [level] 1 is a card resting in the chat, 2 is floating chrome (header, composer, sheets). Colours follow the chosen theme.
 */
internal fun Modifier.orionGlass(shape: Shape, level: Int = 1): Modifier {
    val tint = Color(0xFFFFE9CC)
    val base = OrionUiPalette.raised
    val top = tint.copy(alpha = if (level >= 2) .10f else .065f).compositeOver(base).copy(alpha = if (level >= 2) .80f else .58f)
    val bottom = tint.copy(alpha = .03f).compositeOver(base).copy(alpha = if (level >= 2) .72f else .42f)
    return this.clip(shape)
        .background(Brush.verticalGradient(listOf(top, bottom)), shape)
        .border(0.6.dp, Brush.verticalGradient(listOf(tint.copy(alpha = if (level >= 2) .30f else .22f), tint.copy(alpha = .05f))), shape)
}

/** Two soft lights behind the glass: the upper one takes the colour of his state, the lower one stays cool. */
internal fun Modifier.orionAmbient(state: Color): Modifier = drawBehind {
    fun glow(color: Color, center: Offset, radius: Float) =
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
    glow(state.copy(alpha = .20f), Offset(size.width * .08f, size.height * .04f), size.width * .95f)
    glow(Color(0xFF8496BE).copy(alpha = .13f), Offset(size.width * 1.05f, size.height * .80f), size.width * .90f)
}

/** The light for each state: warm when with him, blue while working, red when something needs him. */
internal fun orionMoodLight(mode: OrbView.Mode, busy: Boolean): Color = when {
    mode == OrbView.Mode.ERROR || mode == OrbView.Mode.WAITING_APPROVAL -> Color(0xFFE2918A)
    busy || mode == OrbView.Mode.THINKING || mode == OrbView.Mode.ACTING -> Color(0xFF9DB0E6)
    else -> Color(0xFFE8A96B)
}
