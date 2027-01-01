package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding

/** How tall a [PlatformSheet] is. */
enum class SheetSize {
    /** As tall as its content, which the sheet scrolls when it doesn't fit: no lazy lists in it. */
    Content,

    /** Half the screen, dragged up for all of it. The content scrolls itself. */
    Half,

    /** The whole height, for a long list with a search. The content scrolls itself. */
    Full
}

/** A text button in a sheet's title bar. */
class SheetAction(val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * A bottom sheet in the platform's own style, shown for as long as it's in the composition:
 * `if (open) PlatformSheet("Pair", onDismiss = { open = false }) { … }`.
 *
 * On iPhone and iPad it's SwiftUI's `.sheet` with a native title bar, elsewhere Material's
 * `ModalBottomSheet`. [content] sees the calling screen's state as usual, but on iOS it runs in a
 * Compose root of its own: read ViewModels and composition locals (other than the theme and
 * [LocalAppNavigator]) outside and pass them in. A list in a [SheetSize.Half] or [SheetSize.Full]
 * sheet ends with [LocalBottomBarPadding]: on iOS it runs behind the home indicator.
 *
 * One at a time: a sheet can't open another. While not [dismissible] the user can't close it, so a
 * running call always lands in it. [centerTitle] is for Material; iOS always centres it.
 */
@Composable
expect fun PlatformSheet(
    title: String,
    onDismiss: () -> Unit,
    size: SheetSize = SheetSize.Content,
    dismissible: Boolean = true,
    action: SheetAction? = null,
    centerTitle: Boolean = false,
    content: @Composable () -> Unit
)

/** [PlatformSheet] as Material draws it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialSheet(
    title: String,
    onDismiss: () -> Unit,
    size: SheetSize,
    dismissible: Boolean,
    action: SheetAction?,
    centerTitle: Boolean,
    content: @Composable () -> Unit
) {
    val canDismiss by rememberUpdatedState(dismissible)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = size != SheetSize.Half,
        confirmValueChange = { it != SheetValue.Hidden || canDismiss }
    )
    ModalBottomSheet(onDismissRequest = { if (canDismiss) onDismiss() }, sheetState = sheetState) {
        Column((if (size == SheetSize.Full) Modifier.fillMaxHeight() else Modifier).imePadding()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 20.dp, end = if (action == null) 20.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (centerTitle) FontWeight.SemiBold else null,
                    textAlign = if (centerTitle) TextAlign.Center else null,
                    modifier = Modifier.weight(1f)
                )
                if (action != null) TextButton(onClick = action.onClick, enabled = action.enabled) { Text(action.label) }
            }
            if (size == SheetSize.Content) {
                Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { content() }
            } else {
                // The sheet keeps clear of the navigation bar itself, and the page's tab bar isn't under it.
                CompositionLocalProvider(LocalBottomBarPadding provides 0.dp, content = content)
            }
        }
    }
}
