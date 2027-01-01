package com.codeskraps.freqdroid.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.util.prefs.Preferences

/** The window's size, place and whether it was maximised, kept across launches. */
internal object WindowPrefs {
    private val prefs = Preferences.userRoot().node("com/codeskraps/freqdroid/window")

    fun restore(): WindowState {
        val width = prefs.getFloat("width", 1200f)
        val height = prefs.getFloat("height", 800f)
        val x = prefs.getFloat("x", Float.NaN)
        val y = prefs.getFloat("y", Float.NaN)
        return WindowState(
            placement = if (prefs.getBoolean("maximized", false)) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = if (x.isNaN() || y.isNaN()) WindowPosition.PlatformDefault else WindowPosition(x.dp, y.dp),
            size = DpSize(width.dp, height.dp),
        )
    }

    fun save(state: WindowState) {
        prefs.putBoolean("maximized", state.placement == WindowPlacement.Maximized)
        // A maximised window keeps the size it goes back to.
        if (state.placement == WindowPlacement.Floating) {
            prefs.putFloat("width", state.size.width.value)
            prefs.putFloat("height", state.size.height.value)
            (state.position as? WindowPosition.Absolute)?.let {
                prefs.putFloat("x", it.x.value)
                prefs.putFloat("y", it.y.value)
            }
        }
    }
}
