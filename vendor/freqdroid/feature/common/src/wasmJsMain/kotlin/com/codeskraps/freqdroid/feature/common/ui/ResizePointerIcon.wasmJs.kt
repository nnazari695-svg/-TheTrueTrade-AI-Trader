package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.fromKeyword

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun resizePointerIcon(orientation: Orientation): PointerIcon =
    PointerIcon.fromKeyword(if (orientation == Orientation.Horizontal) "col-resize" else "row-resize")
