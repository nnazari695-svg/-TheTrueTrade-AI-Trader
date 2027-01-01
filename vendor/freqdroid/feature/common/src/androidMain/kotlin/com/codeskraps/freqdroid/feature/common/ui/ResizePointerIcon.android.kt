package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.input.pointer.PointerIcon
import android.view.PointerIcon as AndroidPointerIcon

internal actual fun resizePointerIcon(orientation: Orientation): PointerIcon = PointerIcon(
    if (orientation == Orientation.Horizontal) AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
    else AndroidPointerIcon.TYPE_VERTICAL_DOUBLE_ARROW
)
