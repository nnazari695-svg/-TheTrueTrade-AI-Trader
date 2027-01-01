package com.codeskraps.freqdroid.feature.common.lock

/**
 * The device's own lock, [AppLock]'s shortcut past its PIN and the way back from a forgotten one:
 * biometrics with the device's passcode, PIN or pattern to fall back on. Android's is
 * `BiometricPrompt` (`:app`), iPhone's `LAContext` (`:shared`). The web has none: there App lock
 * is the PIN alone.
 */
interface DeviceAuth {
    /** The device has a lock to ask for. */
    fun isAvailable(): Boolean

    /** What it's called, for "Unlock with …" and "Use …": "Face ID", "fingerprint or face". */
    fun methodName(): String

    /** Asks for it, with [reason] as the prompt's title. True once it's given; false if cancelled or failed. */
    suspend fun authenticate(reason: String): Boolean
}
