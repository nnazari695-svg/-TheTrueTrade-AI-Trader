package com.codeskraps.freqdroid.core.notifications.fcm

import kotlinx.coroutines.CoroutineDispatcher

/**
 * Where the device's relay registration and X25519 key pair live: encrypted
 * SharedPreferences on Android ([FcmKeyStore]), the Keychain on iPhone, shared with the
 * Notification Service Extension that decrypts pushes.
 */
interface PushKeyStore {
    /** The X25519 public key in base64, creating and storing a key pair on first use; null if it can't. */
    fun publicKeyBase64(): String?

    /**
     * Opens what the relay sealed to this device's key (the claimed manage secret); null if it
     * doesn't open. A libsodium sealed box on Android, HPKE on iPhone (docs/push-relay.md).
     */
    fun openSealedBox(ciphertext: ByteArray): ByteArray?

    var deviceToken: String?

    /**
     * Authorises updating ([deviceToken] keeps working across push token rotation) and
     * deleting the relay registration. Null for devices registered before the relay issued
     * one, until they claim it.
     */
    var manageSecret: String?

    /** The push token last sent to the relay (FCM's or APNs's); used to detect rotation. */
    var lastRegisteredFcmToken: String?
}

/** The OS push service: Firebase Cloud Messaging on Android, APNs on iPhone. */
interface PushTokenSource {
    /** What the relay calls this device: `android`, `ios` or `ios-sandbox`. */
    val platform: String

    /** Makes sure the push service delivers to the app and returns its current token, or null. */
    suspend fun fetchToken(): String?

    /** The relay registration is gone; the push service needn't keep a token fresh any more. */
    fun onUnregistered()
}

/** Where relay HTTP calls run: IO where the platform has it. */
internal expect val relayDispatcher: CoroutineDispatcher
