package com.codeskraps.freqdroid.core.notifications.fcm

import com.google.firebase.messaging.FirebaseMessaging
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CompletableDeferred

/** FCM tokens for [FcmRegistrar] on Android. */
class FirebaseTokenSource : PushTokenSource {

    override val platform: String = "android"

    // Messaging 25.1.0 deprecated getToken/onNewToken in favour of registering by Firebase
    // installation ID. They still work; moving off them changes what the relay sends to (and
    // with it the webhook URL), so that migration is its own change.
    @Suppress("DEPRECATION")
    override suspend fun fetchToken(): String? {
        // Off in the manifest; on from here so Firebase keeps the token fresh while FCM is chosen.
        FirebaseMessaging.getInstance().isAutoInitEnabled = true
        val deferred = CompletableDeferred<String?>()
        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (task.isSuccessful) deferred.complete(task.result)
                else {
                    Napier.w("FcmRegistrar: getToken failed: ${task.exception?.message}")
                    deferred.complete(null)
                }
            }
        return deferred.await()
    }

    override fun onUnregistered() {
        FirebaseMessaging.getInstance().isAutoInitEnabled = false
    }
}
