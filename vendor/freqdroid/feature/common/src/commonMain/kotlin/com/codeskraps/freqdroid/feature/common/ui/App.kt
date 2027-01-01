package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.feature.common.theme.FreqDarkColorScheme
import com.codeskraps.freqdroid.feature.common.theme.FreqLightColorScheme
import com.codeskraps.freqdroid.feature.common.theme.ThemeMode
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.theme.withPrimary
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import org.koin.compose.koinInject

/**
 * [onDarkThemeChange] gets the theme the app actually shows (the in-app choice, or the system
 * one under System), first on composition and again whenever it changes. Android uses it to
 * keep the status and navigation bar icons readable when the in-app theme differs from the
 * phone's.
 */
@Composable
fun App(
    onDarkThemeChange: (dark: Boolean) -> Unit = {},
    content: @Composable () -> Unit
) = AppTheme(onDarkThemeChange) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        content()
    }
}

/** [App]'s theme on no background, for what draws on a native one (a sheet on iOS). */
@Composable
fun AppTheme(
    onDarkThemeChange: (dark: Boolean) -> Unit = {},
    content: @Composable () -> Unit
) {
    val uiPrefs: UiPrefs = koinInject()
    val themeMode by uiPrefs.themeMode.collectAsState()
    val primaryColor by uiPrefs.primaryColor.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT  -> false
        ThemeMode.DARK   -> true
    }
    val currentOnDarkThemeChange by rememberUpdatedState(onDarkThemeChange)
    DisposableEffect(dark) {
        currentOnDarkThemeChange(dark)
        onDispose { }
    }
    val baseScheme = if (dark) FreqDarkColorScheme else FreqLightColorScheme
    val primary = primaryColor
    val colorScheme = if (primary != null) {
        baseScheme.withPrimary(primary, dark)
    } else {
        baseScheme
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
