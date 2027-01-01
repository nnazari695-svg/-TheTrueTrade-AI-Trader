package com.codeskraps.freqdroid.shared.push

import com.codeskraps.freqdroid.core.notifications.fcm.PushKeyStore
import kotlin.io.encoding.Base64

/** [PushKeyStore] in the Keychain, through [IosPushPlatform]. */
class IosPushKeyStore(private val push: IosPushPlatform) : PushKeyStore {

    override fun publicKeyBase64(): String? = push.publicKeyBase64()

    override fun openSealedBox(ciphertext: ByteArray): ByteArray? =
        push.openSealedBox(Base64.encode(ciphertext))?.let { runCatching { Base64.decode(it) }.getOrNull() }

    override var deviceToken: String?
        get() = push.readItem(KEY_DEVICE_TOKEN)
        set(value) = push.writeItem(KEY_DEVICE_TOKEN, value)

    override var manageSecret: String?
        get() = push.readItem(KEY_MANAGE_SECRET)
        set(value) = push.writeItem(KEY_MANAGE_SECRET, value)

    override var lastRegisteredFcmToken: String?
        get() = push.readItem(KEY_LAST_TOKEN)
        set(value) = push.writeItem(KEY_LAST_TOKEN, value)

    private companion object {
        const val KEY_DEVICE_TOKEN = "relay.deviceToken"
        const val KEY_MANAGE_SECRET = "relay.manageSecret"
        const val KEY_LAST_TOKEN = "relay.lastApnsToken"
    }
}
