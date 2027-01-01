package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import org.koin.compose.koinInject

/**
 * Privacy mode's eye, for the bars where the balance is the headline (the Bots tab's summary and
 * the Bot screen; beside the rail only the Bots tab's own, [LocalWideShell]): an open eye while amounts show, struck through while they're hidden. Also
 * Settings → Privacy → Hide amounts.
 */
@Composable
fun rememberHideAmountsAction(): ChromeAction {
    val uiPrefs: UiPrefs = koinInject()
    val hidden by uiPrefs.hideAmounts.collectAsState()
    return ChromeAction(
        icon = if (hidden) ChromeIcon.AmountsHidden else ChromeIcon.AmountsShown,
        label = if (hidden) "Show amounts" else "Hide amounts",
        onClick = { uiPrefs.setHideAmounts(!uiPrefs.hideAmounts.value) }
    )
}
