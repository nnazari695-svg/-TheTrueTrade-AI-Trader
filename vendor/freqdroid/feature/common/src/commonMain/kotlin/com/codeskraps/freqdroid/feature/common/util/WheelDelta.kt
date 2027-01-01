package com.codeskraps.freqdroid.feature.common.util

/**
 * A mouse wheel's notch in `PointerInputChange.scrollDelta`: 1 where Compose counts notches
 * (desktop, Android, iPad), 100 on the web, where it passes the browser's pixels. A trackpad's
 * small steps are fractions of it.
 */
expect val WheelDeltaPerNotch: Float
