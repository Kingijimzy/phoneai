package com.phoneai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * The header's pop-up card: it grows out of the button that opened it (spring from the top-right
 * corner), rows press in under the finger, and it fades out quickly when dismissed.
 * Place it inside the same Box as the button; it hangs just under it, right-aligned.
 */
@Composable
internal fun OrionMenuCard(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    if (!state.currentState && !state.targetState) return
    val density = LocalDensity.current
    val drop = with(density) { 46.dp.roundToPx() }
    val origin = TransformOrigin(1f, 0f)
    val shape = RoundedCornerShape(22.dp)
    Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, drop), onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        AnimatedVisibility(
            visibleState = state,
            enter = fadeIn(tween(120)) + scaleIn(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium), initialScale = 0.82f, transformOrigin = origin),
            exit = fadeOut(tween(90)) + scaleOut(tween(110), targetScale = 0.9f, transformOrigin = origin)
        ) {
            Column(
                Modifier.width(272.dp).heightIn(max = 560.dp)
                    .shadow(20.dp, shape, ambientColor = OrionUiPalette.background, spotColor = OrionUiPalette.background)
                    .clip(shape).background(OrionUiPalette.panel)
                    .border(BorderStroke(1.dp, OrionUiPalette.border), shape)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun OrionMenuSection(title: String) {
    Text(
        title.uppercase(), color = OrionUiPalette.muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp)
    )
}

@Composable
internal fun OrionMenuDivider() {
    Spacer(Modifier.height(6.dp))
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(OrionUiPalette.border))
    Spacer(Modifier.height(2.dp))
}

@Composable
internal fun OrionMenuRow(label: String, icon: ImageVector, hint: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) OrionUiPalette.danger else OrionUiPalette.accent
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            .pressScale(0.97f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)) }
        Column(Modifier.weight(1f)) {
            Text(label, color = if (danger) OrionUiPalette.danger else OrionUiPalette.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            if (hint != null) Text(hint, color = OrionUiPalette.muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}
