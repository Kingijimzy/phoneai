package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
    // Resting content has no outline and barely any fill: it belongs to the page, not to a box on it.
    if (level <= 1) return this.clip(shape).background(tint.copy(alpha = .045f), shape)
    val base = if (level >= 3) OrionUiPalette.panel else OrionUiPalette.raised
    val top = tint.copy(alpha = .06f).compositeOver(base).copy(alpha = if (level >= 3) .97f else .62f)
    val bottom = base.copy(alpha = if (level >= 3) .96f else .50f)
    return this.clip(shape)
        .background(Brush.verticalGradient(listOf(top, bottom)), shape)
        .border(0.6.dp, Brush.verticalGradient(listOf(tint.copy(alpha = if (level >= 3) .18f else .10f), Color.Transparent)), shape)
}

/** Content dissolves under the header instead of being cut by it. */
internal fun Modifier.orionTopFade(height: androidx.compose.ui.unit.Dp = 30.dp): Modifier =
    this.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = height.toPx()), size = androidx.compose.ui.geometry.Size(size.width, height.toPx()), blendMode = BlendMode.DstIn)
    }

/** Two soft lights behind the glass: the upper one takes the colour of his state, the lower one stays cool. */
internal fun Modifier.orionAmbient(state: Color): Modifier = drawBehind {
    fun glow(color: Color, center: Offset, radius: Float) =
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
    glow(state.copy(alpha = .12f), Offset(size.width * .08f, size.height * .04f), size.width * .95f)
    glow(OrionUiPalette.accent.copy(alpha = .07f), Offset(size.width * 1.05f, size.height * .80f), size.width * .90f)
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

/** The lights are shades of the chosen theme, so graphite stays black, grey and silver. */
internal val OrionAuroraViolet get() = lerp(Color(0xFF3A3D44), OrionUiPalette.accent, .25f)
internal val OrionAuroraBlue get() = lerp(Color(0xFF6B7078), OrionUiPalette.accent, .45f)
internal val OrionAuroraCyan get() = lerp(OrionUiPalette.accent, Color.White, .15f)
internal val OrionAuroraBrush get() = Brush.linearGradient(listOf(lerp(OrionUiPalette.raised, OrionUiPalette.accent, .14f), lerp(OrionUiPalette.raised, OrionUiPalette.accent, .38f)))

/** Light rising from the bottom edge, behind the composer. [lift] is 0..1: it rises while he works. */
internal fun Modifier.orionAurora(lift: Float): Modifier = drawBehind {
    fun glow(color: Color, center: Offset, radius: Float) =
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
    val k = .55f + .45f * lift.coerceIn(0f, 1f)
    glow(OrionAuroraViolet.copy(alpha = .30f * k), Offset(size.width * .02f, size.height), size.width * (.80f + .20f * lift))
    glow(OrionAuroraBlue.copy(alpha = .26f * k), Offset(size.width * .48f, size.height * 1.04f), size.width * (.82f + .24f * lift))
    glow(OrionAuroraCyan.copy(alpha = .12f * k), Offset(size.width * 1.04f, size.height * .97f), size.width * (.70f + .20f * lift))
}
