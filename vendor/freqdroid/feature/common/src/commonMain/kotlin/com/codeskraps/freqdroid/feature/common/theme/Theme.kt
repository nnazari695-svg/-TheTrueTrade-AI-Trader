package com.codeskraps.freqdroid.feature.common.theme

import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.ReadOnlyComposable

// ---------------------------------------------------------------------------
// FreqUI Primary palette — teal/cyan scale
// ---------------------------------------------------------------------------
val Primary100 = Color(0xFFB8F4FF)
val Primary200 = Color(0xFF75EAFF)
val Primary300 = Color(0xFF2EE0FF)
val Primary400 = Color(0xFF00C3E6)
val Primary500 = Color(0xFF0089A1)
val Primary600 = Color(0xFF006C80) // main brand colour
val Primary700 = Color(0xFF005261)
val Primary800 = Color(0xFF003842)
val Primary900 = Color(0xFF001A1F)

// ---------------------------------------------------------------------------
// Tailwind Slate — used as neutral / surface scale
// ---------------------------------------------------------------------------
val Slate50  = Color(0xFFF8FAFC)
val Slate100 = Color(0xFFF1F5F9)
val Slate200 = Color(0xFFE2E8F0)
val Slate300 = Color(0xFFCBD5E1)
val Slate400 = Color(0xFF94A3B8)
val Slate600 = Color(0xFF475569)
val Slate700 = Color(0xFF334155)
val Slate800 = Color(0xFF1E293B)
val Slate900 = Color(0xFF0F172A)
val Slate950 = Color(0xFF020617)

// ---------------------------------------------------------------------------
// Semantic trading colours
// ---------------------------------------------------------------------------
val ColorProfit = Color(0xFF12BB7B)
val ColorLoss   = Color(0xFFEF5350)
/**
 * Open trade still waiting for its entry order to fill: a light amber on dark surfaces, a
 * darker one on light surfaces where the light amber is hard to read.
 */
val ColorPending: Color
    @Composable @ReadOnlyComposable
    get() = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFFB45309) else Color(0xFFFFAB40)

// ---------------------------------------------------------------------------
// Material3 colour schemes
// ---------------------------------------------------------------------------

val FreqLightColorScheme = lightColorScheme(
    // Primary
    primary          = Primary600,
    onPrimary        = Color.White,
    primaryContainer = Primary100,
    onPrimaryContainer = Primary900,

    // Secondary (muted teal)
    secondary          = Primary500,
    onSecondary        = Color.White,
    secondaryContainer = Primary200,
    onSecondaryContainer = Primary800,

    // Tertiary — profit green
    tertiary          = ColorProfit,
    onTertiary        = Color.White,
    tertiaryContainer = Color(0xFFB7F5DC),
    onTertiaryContainer = Color(0xFF003822),

    // Error — loss red
    error          = ColorLoss,
    onError        = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),

    // Background / Surface — light slate
    background = Slate50,
    onBackground = Slate900,

    surface        = Slate50,
    onSurface      = Slate900,
    surfaceVariant = Slate200,
    onSurfaceVariant = Slate600,

    outline        = Slate300,
    outlineVariant = Slate200,

    inverseSurface   = Slate800,
    inverseOnSurface = Slate100,
    inversePrimary   = Primary300,

    surfaceContainerLowest  = Color.White,
    surfaceContainerLow     = Slate100,
    surfaceContainer        = Slate200,
    surfaceContainerHigh    = Slate300,
    surfaceContainerHighest = Slate400,
)

val FreqDarkColorScheme = darkColorScheme(
    // Primary
    primary          = Primary300,
    onPrimary        = Primary900,
    primaryContainer = Primary700,
    onPrimaryContainer = Primary100,

    // Secondary
    secondary          = Primary400,
    onSecondary        = Primary900,
    secondaryContainer = Primary800,
    onSecondaryContainer = Primary200,

    // Tertiary — profit green
    tertiary          = ColorProfit,
    onTertiary        = Color.Black,
    tertiaryContainer = Color(0xFF005236),
    onTertiaryContainer = Color(0xFFB7F5DC),

    // Error — loss red
    error          = Color(0xFFFFB4AB),
    onError        = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),

    // Background / Surface — dark slate
    background = Slate950,
    onBackground = Slate100,

    surface        = Slate950,
    onSurface      = Slate100,
    surfaceVariant = Slate800,
    onSurfaceVariant = Slate300,

    outline        = Slate600,
    outlineVariant = Slate700,

    inverseSurface   = Slate100,
    inverseOnSurface = Slate800,
    inversePrimary   = Primary600,

    surfaceContainerLowest  = Slate950,
    surfaceContainerLow     = Slate950,
    surfaceContainer        = Slate900,
    surfaceContainerHigh    = Slate800,
    surfaceContainerHighest = Slate700,
)

/**
 * A list's divider: the text colour at [darkAlpha] on the dark theme and at half that on the light
 * one, where the same dark-on-light line reads much stronger than light-on-dark.
 */
@Composable
@ReadOnlyComposable
fun dividerColor(darkAlpha: Float = 0.06f): Color {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.surface.luminance() > 0.5f
    return scheme.onSurface.copy(alpha = if (light) darkAlpha / 2 else darkAlpha)
}

// App-wide card background — one step from the root background
@Composable
fun freqCardColors(): CardColors = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceVariant
)

// ---------------------------------------------------------------------------
// HSL helpers (pure Kotlin, multiplatform-safe)
// ---------------------------------------------------------------------------

internal fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f  -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else     -> Triple(c, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m)
}

internal fun Color.toHsl(): Triple<Float, Float, Float> {
    val r = red; val g = green; val b = blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b)
    val l = (max + min) / 2f
    val d = max - min
    if (d == 0f) return Triple(0f, 0f, l)
    val s = d / (1f - kotlin.math.abs(2f * l - 1f))
    val h = when (max) {
        r    -> 60f * (((g - b) / d) % 6f)
        g    -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return Triple(h, s, l)
}

// ---------------------------------------------------------------------------
// Dynamic primary colour override
// ---------------------------------------------------------------------------

fun ColorScheme.withPrimary(primary: Color, dark: Boolean): ColorScheme {
    val (h, s, _) = primary.toHsl()
    val luminance = 0.2126f * primary.red + 0.7152f * primary.green + 0.0722f * primary.blue
    val onPrimary = if (luminance > 0.35f) Color.Black else Color.White

    val containerL = if (dark) 0.25f else 0.85f
    val containerS = (s * 0.6f).coerceIn(0f, 1f)
    val primaryContainer = hslToColor(h, containerS, containerL)
    val onPrimaryContainer = hslToColor(h, (s * 0.5f).coerceIn(0f, 1f), if (dark) 0.85f else 0.15f)

    val secL = if (dark) 0.55f else 0.45f
    val secondary = hslToColor(h, (s * 0.5f).coerceIn(0f, 1f), secL)
    val onSecondary = if (dark) Color.Black else Color.White
    val secondaryContainer = hslToColor(h, (s * 0.3f).coerceIn(0f, 1f), if (dark) 0.20f else 0.90f)
    val onSecondaryContainer = hslToColor(h, (s * 0.4f).coerceIn(0f, 1f), if (dark) 0.90f else 0.10f)

    return copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
    )
}
