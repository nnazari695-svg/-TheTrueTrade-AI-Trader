package com.codeskraps.freqdroid

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

// The scrims enableEdgeToEdge() uses by default behind 3-button navigation (androidx.activity).
private val NavBarLightScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val NavBarDarkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Edge-to-edge with bar icons that follow the theme the app shows, not the system one:
 * light icons when [dark], dark icons otherwise. Same bar styles as enableEdgeToEdge()'s
 * defaults otherwise. Call it again whenever the app's theme changes.
 */
fun ComponentActivity.applySystemBarStyle(dark: Boolean) {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
        navigationBarStyle = SystemBarStyle.auto(NavBarLightScrim, NavBarDarkScrim) { dark }
    )
}
