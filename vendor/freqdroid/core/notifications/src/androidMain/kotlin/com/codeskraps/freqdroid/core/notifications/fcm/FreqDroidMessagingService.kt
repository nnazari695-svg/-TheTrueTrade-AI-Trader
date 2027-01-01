package com.codeskraps.freqdroid.core.notifications.fcm

import android.util.Base64
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.PushWidgetRefresh
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Receives FCM messages, decrypts the sealed-box payload, shows a notification and has the
 * home-screen widgets refreshed.
 *
 * The relay sends data-only FCM messages with field "p" (base64 sealed-box) and "v" (version).
 * Version "1" = sealed-box of raw FreqTrade webhook JSON.
 */
class FreqDroidMessagingService : FirebaseMessagingService(), KoinComponent {

    private val keyStore: FcmKeyStore by inject()
    private val crypto: FcmCrypto by inject()
    private val registrar: FcmRegistrar by inject()
    private val notifier: FcmNotifier by inject()
    private val notificationLocalDataSource: NotificationLocalDataSource by inject()
    private val widgets: PushWidgetRefresh by inject()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val ciphertextB64 = data["p"]
        val version = data["v"]
        if (ciphertextB64.isNullOrEmpty()) {
            Napier.w("FCM: message missing 'p' data field; ignoring")
            return
        }
        if (version != "1") {
            Napier.w("FCM: unknown payload version=$version; ignoring")
            return
        }

        val ciphertext = runCatching { Base64.decode(ciphertextB64, Base64.NO_WRAP) }.getOrNull()
        if (ciphertext == null) {
            Napier.w("FCM: invalid base64 in 'p' field")
            return
        }

        val keypair = keyStore.getOrCreateKeyPair()
        val plaintext = crypto.openSealedBox(ciphertext, keypair.sec, keypair.pub)
        if (plaintext == null) {
            Napier.w("FCM: sealed-box decrypt failed (key mismatch or tampered)")
            return
        }

        val parsed = parseFcmPayload(plaintext)
        val itemId = "fcm-${message.messageId ?: "${message.sentTime}-${System.nanoTime()}"}"
        // Persist BEFORE posting the system notification so the inbox row and
        // unread badge are in place by the time the user sees the tray entry.
        // FirebaseMessagingService runs onMessageReceived on a worker thread
        // and allows ~20s of work, so blocking here is safe and avoids the
        // process being killed mid-insert.
        runBlocking {
            notificationLocalDataSource.insert(
                NotificationItem(
                    ntfyId = itemId,
                    botName = parsed.botName,
                    title = parsed.title,
                    message = parsed.message,
                    topic = "fcm",
                    priority = 5,
                    receivedAt = if (message.sentTime > 0) message.sentTime else System.currentTimeMillis(),
                    type = WebhookAlert.eventType(parsed.message, parsed.title, parsed.type),
                )
            )
        }
        notifier.show(parsed, itemId)
        widgets.onPush()
    }

    // Deprecated in Messaging 25.1.0 along with getToken; see FcmRegistrar.fetchFcmToken.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        Napier.d("FCM: new token, re-registering with relay")
        scope.launch { registrar.onFcmTokenRotated(token) }
    }
}
