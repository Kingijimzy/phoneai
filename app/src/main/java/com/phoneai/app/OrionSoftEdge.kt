package com.phoneai.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/** The app's no-outline look: surfaces are told apart by soft fill and spacing, never by a drawn border. */
@Suppress("UNUSED_PARAMETER")
internal fun Modifier.softEdge(shape: Shape): Modifier = this
