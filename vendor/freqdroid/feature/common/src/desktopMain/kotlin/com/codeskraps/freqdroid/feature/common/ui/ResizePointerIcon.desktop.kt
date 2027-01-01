package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.input.pointer.PointerIcon
import java.awt.Cursor

internal actual fun resizePointerIcon(orientation: Orientation): PointerIcon = PointerIcon(
    Cursor(if (orientation == Orientation.Horizontal) Cursor.E_RESIZE_CURSOR else Cursor.N_RESIZE_CURSOR)
)
