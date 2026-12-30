package com.phoneai.app

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.BackHandler
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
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
    OrionBottomSheet(expanded, onDismiss, content)
}

internal object OrionSheets {
    class Entry {
        var visible by mutableStateOf(false)
        var dismiss: () -> Unit = {}
        var content by mutableStateOf<@Composable ColumnScope.() -> Unit>({})
    }

    val entries = mutableStateListOf<Entry>()
}

/** Declares a menu sheet; [OrionSheetHost] draws it over the screen. */
@Composable
internal fun OrionBottomSheet(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val entry = remember { OrionSheets.Entry() }
    SideEffect { entry.visible = expanded; entry.dismiss = onDismiss; entry.content = content }
    DisposableEffect(entry) { OrionSheets.entries.add(entry); onDispose { OrionSheets.entries.remove(entry) } }
}

/** One place for every menu: slides up on the GPU with a soft spring, tap outside or Back to close. */
@Composable
internal fun OrionSheetHost(modifier: Modifier = Modifier) {
    OrionSheets.entries.forEach { entry -> key(entry) { SheetLayer(entry, modifier) } }
}

@Composable
private fun SheetLayer(entry: OrionSheets.Entry, modifier: Modifier) {
    val progress = animateFloatAsState(
        if (entry.visible) 1f else 0f,
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f), label = "sheet"
    )
    val shown by remember { derivedStateOf { entry.visible || progress.value > 0.001f } }
    if (!shown) return
    val focus = LocalFocusManager.current
    LaunchedEffect(entry.visible) { if (entry.visible) focus.clearFocus() }
    BackHandler(enabled = entry.visible) { entry.dismiss() }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }.background(Color(0x99000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { entry.dismiss() }
        )
        val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 620.dp)
                .graphicsLayer { translationY = (1f - progress.value) * size.height }
                .background(OrionUiPalette.background, shape).orionGlass(shape, 3)
                // Taps inside the sheet stay inside it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.padding(top = 10.dp, bottom = 4.dp).size(width = 36.dp, height = 4.dp).background(OrionUiPalette.borderStrong, RoundedCornerShape(50)))
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 14.dp), content = entry.content)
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
