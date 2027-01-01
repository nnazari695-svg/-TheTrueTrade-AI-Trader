package com.codeskraps.freqdroid.core.notifications.fcm

import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64

/**
 * Orchestrates the lifecycle of the relay registration, on Android (FCM) and iPhone (APNs):
 *  1. Get the current push token from [tokenSource]
 *  2. Ensure an X25519 keypair exists
 *  3. POST /v1/register on first use, or PUT the new push token when it rotates
 *
 * Idempotent — can be called repeatedly. A rotated push token is sent to the relay
 * under the same device token, so the webhook URL in the user's bot configs keeps
 * working; only a relay that no longer knows the device gets a fresh register.
 */
class FcmRegistrar(
    private val keyStore: PushKeyStore,
    private val relayClient: FcmRelayClient,
    private val tokenSource: PushTokenSource,
) : FcmStatus {

    private val mutex = Mutex()

    private val _state = MutableStateFlow<FcmRegistrationState>(FcmRegistrationState.Idle)

    /** Whether this device holds a relay registration (a device token). */
    val isRegistered: Boolean get() = keyStore.deviceToken != null
    override val state: StateFlow<FcmRegistrationState> = _state.asStateFlow()

    /** Get the current push token, register with relay if needed. */
    override suspend fun ensureRegistered(): String? = mutex.withLock {
        val fcmToken = tokenSource.fetchToken() ?: run {
            _state.value = FcmRegistrationState.Failed("no push token")
            return null
        }
        register(fcmToken)
    }

    /** Called from FreqDroidMessagingService.onNewToken when FCM rotates the token (Android). */
    suspend fun onFcmTokenRotated(newToken: String): String? = mutex.withLock {
        // Only follow a rotation for a device that is already registered. A token Firebase issues
        // on its own (first start, before auto-init was turned off) must not register the device:
        // that happens only through ensureRegistered, when the user picks push-relay delivery.
        if (keyStore.deviceToken == null) return@withLock null
        register(newToken)
    }

    private suspend fun register(fcmToken: String): String? {
        val existing = keyStore.deviceToken
        if (existing != null) {
            // Devices registered before the relay issued manage secrets claim one, so
            // their next rotation can keep the device token too.
            val secret = keyStore.manageSecret ?: claimManageSecret(existing)
            if (keyStore.lastRegisteredFcmToken == fcmToken) {
                _state.value = FcmRegistrationState.Registered(existing)
                return existing
            }
            if (secret != null) {
                _state.value = FcmRegistrationState.Registering
                when (relayClient.updateFcmToken(existing, secret, fcmToken, tokenSource.platform)) {
                    FcmRelayClient.UpdateResult.Updated -> {
                        keyStore.lastRegisteredFcmToken = fcmToken
                        Napier.d("FcmRegistrar: push token rotated, deviceToken kept")
                        _state.value = FcmRegistrationState.Registered(existing)
                        return existing
                    }
                    FcmRelayClient.UpdateResult.NotRegistered -> {
                        Napier.d("FcmRegistrar: relay no longer knows the device, registering afresh")
                    }
                    FcmRelayClient.UpdateResult.Failed -> {
                        // Registering afresh would change the webhook URL. Keep the device
                        // token; the next ensureRegistered sees the token still differs
                        // from lastRegisteredFcmToken and tries again.
                        Napier.w("FcmRegistrar: relay update failed")
                        _state.value = FcmRegistrationState.Failed("relay update failed")
                        return null
                    }
                }
            }
        }

        _state.value = FcmRegistrationState.Registering
        val pubB64 = keyStore.publicKeyBase64() ?: run {
            Napier.w("FcmRegistrar: no key pair")
            _state.value = FcmRegistrationState.Failed("no encryption key")
            return null
        }

        val registration = relayClient.register(fcmToken, pubB64, tokenSource.platform)
        if (registration == null) {
            Napier.w("FcmRegistrar: relay register failed")
            _state.value = FcmRegistrationState.Failed("relay register failed")
            return null
        }

        val deviceToken = registration.deviceToken
        keyStore.deviceToken = deviceToken
        keyStore.manageSecret = registration.manageSecret
        keyStore.lastRegisteredFcmToken = fcmToken
        Napier.d("FcmRegistrar: registered, deviceToken=${deviceToken.take(8)}…")
        _state.value = FcmRegistrationState.Registered(deviceToken)
        return deviceToken
    }

    /** Opens the secret the relay sealed to this device's key; null if there is none. */
    private suspend fun claimManageSecret(deviceToken: String): String? {
        val claimed = relayClient.claim(deviceToken) as? FcmRelayClient.ClaimResult.Claimed
            ?: return null
        val sealed = runCatching { Base64.decode(claimed.sealedSecret) }.getOrNull()
        val secret = sealed?.let { keyStore.openSealedBox(it) }?.decodeToString()
        if (secret == null) {
            Napier.w("FcmRegistrar: could not open claimed manage secret")
            return null
        }
        keyStore.manageSecret = secret
        return secret
    }

    override suspend fun unregister(): Boolean = mutex.withLock {
        val token = keyStore.deviceToken ?: return@withLock true
        val ok = relayClient.unregister(token, keyStore.manageSecret)
        clearRegistration()
        tokenSource.onUnregistered()
        _state.value = FcmRegistrationState.Idle
        ok
    }

    override suspend fun verifyRegistered() = mutex.withLock {
        val token = keyStore.deviceToken
        if (token == null) {
            _state.value = FcmRegistrationState.Idle
            return@withLock
        }
        _state.value = FcmRegistrationState.Verifying
        when (relayClient.verify(token)) {
            FcmRelayClient.VerifyResult.Registered -> {
                _state.value = FcmRegistrationState.Registered(token)
            }
            FcmRelayClient.VerifyResult.NotRegistered -> {
                Napier.d("FcmRegistrar: relay reports token unknown, clearing local cache")
                clearRegistration()
                _state.value = FcmRegistrationState.Idle
            }
            FcmRelayClient.VerifyResult.Unknown -> {
                _state.value = FcmRegistrationState.Registered(token)
            }
        }
    }

    private fun clearRegistration() {
        keyStore.deviceToken = null
        keyStore.manageSecret = null
        keyStore.lastRegisteredFcmToken = null
    }
}
