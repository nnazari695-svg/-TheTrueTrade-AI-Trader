package com.codeskraps.freqdroid.shared.push

import com.codeskraps.freqdroid.core.notifications.fcm.PushTokenSource
import io.github.aakira.napier.Napier
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds

/**
 * APNs device tokens for [com.codeskraps.freqdroid.core.notifications.fcm.FcmRegistrar].
 *
 * Asks for the token on every call, which Apple recommends at each launch: iOS hands out
 * a new one after a restore or reinstall, and the registrar then PUTs it to the relay.
 */
class IosPushTokenSource(private val push: IosPushPlatform) : PushTokenSource {

    override val platform: String get() = push.relayPlatform

    override suspend fun fetchToken(): String? = withTimeoutOrNull(TIMEOUT) {
        suspendCancellableCoroutine { cont ->
            push.requestDeviceToken { token ->
                if (cont.isActive) cont.resume(token)
            }
        }
    } ?: run {
        Napier.w("IosPushTokenSource: no APNs device token")
        null
    }

    // Apple advises against unregisterForRemoteNotifications for an app that may turn push on
    // again; without a relay registration nobody can push to this token anyway.
    override fun onUnregistered() = Unit

    private companion object {
        val TIMEOUT = 30.seconds
    }
}
