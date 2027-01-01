package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformSheet(
    title: String,
    onDismiss: () -> Unit,
    size: SheetSize,
    dismissible: Boolean,
    action: SheetAction?,
    centerTitle: Boolean,
    content: @Composable () -> Unit
) = MaterialSheet(title, onDismiss, size, dismissible, action, centerTitle, content)
