package com.codeskraps.freqdroid.core.notifications.fcm

import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stub [FcmStatus] for platforms without FCM support (iOS, web).
 * Always reports [FcmRegistrationState.Idle] and registration calls are no-ops.
 */
class NoOpFcmStatus : FcmStatus {
    private val _state = MutableStateFlow<FcmRegistrationState>(FcmRegistrationState.Idle)
    override val state: StateFlow<FcmRegistrationState> = _state.asStateFlow()
    override suspend fun ensureRegistered(): String? = null
    override suspend fun unregister(): Boolean = true
    override suspend fun verifyRegistered() = Unit
}
