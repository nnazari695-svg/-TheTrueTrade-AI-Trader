package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True when the tabs are a rail on the left (`AppNavigation`, a wide window) rather than the
 * floating bar. The rail has Settings too, so no screen's bar does, and privacy mode's eye is only
 * on the Bots tab's own screen, which is usually beside the bot's. Never on iPhone and iPad, whose
 * shell is SwiftUI.
 */
val LocalWideShell = staticCompositionLocalOf { false }
