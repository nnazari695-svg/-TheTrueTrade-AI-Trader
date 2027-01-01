package com.codeskraps.freqdroid.domain.ntfy

import kotlinx.coroutines.flow.StateFlow

/**
 * Cross-platform interface for inspecting and controlling the Firebase Cloud Messaging
 * relay registration. Implemented by `FcmRegistrar` on Android; non-Android platforms
 * receive a no-op implementation.
 */
interface FcmStatus {
    val state: StateFlow<FcmRegistrationState>

    /** Get/refresh registration. Returns the device token or null on failure. */
    suspend fun ensureRegistered(): String?

    /** Tell the relay to forget this device. */
    suspend fun unregister(): Boolean

    /**
     * Confirm the cached deviceToken is still known to the relay. If 404, the
     * local cache is cleared and state transitions to [FcmRegistrationState.Idle].
     * Network errors leave the cached state intact.
     */
    suspend fun verifyRegistered()
}

sealed class FcmRegistrationState {
    data object Idle : FcmRegistrationState()
    data object Verifying : FcmRegistrationState()
    data object Registering : FcmRegistrationState()
    data class Registered(val deviceToken: String) : FcmRegistrationState()
    data class Failed(val reason: String) : FcmRegistrationState()
}
