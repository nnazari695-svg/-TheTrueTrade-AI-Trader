package com.codeskraps.freqdroid.feature.bot.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfyTestResult
import com.codeskraps.freqdroid.domain.ntfy.NtfyTester
import com.codeskraps.freqdroid.domain.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NtfySettingsState(
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val deliveryMode: NtfyDeliveryMode = NtfyDeliveryMode.FOREGROUND_SERVICE,
    val pollIntervalMinutes: Int = 60,
    val isTesting: Boolean = false,
    val snackbarMessage: String? = null,
    val isSaved: Boolean = false,
    val fcmState: FcmRegistrationState = FcmRegistrationState.Idle
)

private const val RELAY_BASE_URL = "https://push.freqdroid.com"

class NtfySettingsViewModel(
    private val settings: SettingsRepository,
    private val ntfyTester: NtfyTester,
    private val fcmStatus: FcmStatus
) : ViewModel() {

    private val _state = MutableStateFlow(NtfySettingsState())
    val state: StateFlow<NtfySettingsState> = _state.asStateFlow()

    init {
        _state.update {
            it.copy(
                url = settings.ntfyUrl.value,
                username = settings.ntfyUsername.value,
                password = settings.ntfyPassword.value,
                deliveryMode = settings.ntfyDeliveryMode.value,
                pollIntervalMinutes = settings.ntfyPollIntervalMinutes.value,
                fcmState = fcmStatus.state.value
            )
        }
        fcmStatus.state
            .onEach { fcm -> _state.update { it.copy(fcmState = fcm) } }
            .launchIn(viewModelScope)
        // Re-check the cached deviceToken against the relay so a stale local
        // registration doesn't appear as live with a webhook URL that no
        // longer works.
        viewModelScope.launch { fcmStatus.verifyRegistered() }
    }

    /** Webhook URL the user pastes into FreqTrade's strategy config (when registered). */
    fun fcmWebhookUrl(): String? {
        val deviceToken = (state.value.fcmState as? FcmRegistrationState.Registered)?.deviceToken
            ?: return null
        return "$RELAY_BASE_URL/v1/push/$deviceToken"
    }

    /**
     * FCM-mode primary action. Persists settings, then registers with the relay.
     * Does NOT trigger navigation pop — user stays on the screen to watch the
     * registration outcome.
     */
    fun registerAndSave() {
        val current = _state.value
        settings.setNtfyUrl(current.url.trim())
        settings.setNtfyUsername(current.username.trim())
        settings.setNtfyPassword(current.password.trim())
        settings.setNtfyDeliveryMode(current.deliveryMode)
        settings.setNtfyPollIntervalMinutes(current.pollIntervalMinutes)
        viewModelScope.launch {
            val token = fcmStatus.ensureRegistered()
            val msg = if (token != null) "Registered with push relay"
                      else "Registration failed — see status above"
            _state.update { it.copy(snackbarMessage = msg) }
        }
    }

    fun unregisterFcm() {
        viewModelScope.launch {
            val ok = fcmStatus.unregister()
            _state.update {
                it.copy(snackbarMessage = if (ok) "Unregistered" else "Unregister request failed")
            }
        }
    }

    fun onUrlChange(value: String) {
        _state.update { it.copy(url = value) }
    }

    fun onUsernameChange(value: String) {
        _state.update { it.copy(username = value) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value) }
    }

    fun onDeliveryModeChange(mode: NtfyDeliveryMode) {
        _state.update { it.copy(deliveryMode = mode) }
    }

    fun onPollIntervalChange(minutes: Int) {
        _state.update { it.copy(pollIntervalMinutes = minutes) }
    }

    fun save() {
        val current = _state.value
        settings.setNtfyUrl(current.url.trim())
        settings.setNtfyUsername(current.username.trim())
        settings.setNtfyPassword(current.password.trim())
        settings.setNtfyDeliveryMode(current.deliveryMode)
        settings.setNtfyPollIntervalMinutes(current.pollIntervalMinutes)
        _state.update { it.copy(isSaved = true) }
    }

    fun test() {
        val current = _state.value
        val trimmedUrl = current.url.trimEnd('/')
        if (trimmedUrl.isBlank()) {
            _state.update { it.copy(snackbarMessage = "Enter a server URL first") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isTesting = true) }
            val message = when (val result = ntfyTester.sendTest(trimmedUrl, current.username, current.password)) {
                NtfyTestResult.Sent -> "Test message sent"
                is NtfyTestResult.Rejected -> "Test failed: ${result.status} ${result.description}"
                is NtfyTestResult.Failed -> "Test failed: ${result.message ?: "Unknown error"}"
            }
            _state.update { it.copy(isTesting = false, snackbarMessage = message) }
        }
    }

    fun snackbarShown() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun savedHandled() {
        _state.update { it.copy(isSaved = false) }
    }
}
