package com.codeskraps.freqdroid.shared.push

/**
 * The Swift half of iPhone push (`iosApp/Shared/PushPlatform.swift`): APNs registration and
 * the Keychain items the app shares with its Notification Service Extension, which opens
 * the relay's HPKE pushes (CryptoKit) with the same key pair. Swift can't implement suspend functions,
 * hence the callback.
 *
 * Bytes cross as base64 strings: simpler on both sides than KotlinByteArray.
 */
interface IosPushPlatform {
    /** `ios` or `ios-sandbox`: the APNs environment of this build's provisioning profile. */
    val relayPlatform: String

    /** Registers with APNs; [completion] gets the hex device token, or null if it failed. */
    fun requestDeviceToken(completion: (String?) -> Unit)

    /** The X25519 public key (base64), creating the key pair on first use; null if the Keychain refused. */
    fun publicKeyBase64(): String?

    /** Opens the relay's base64 HPKE-sealed manage secret with the device's key pair; the plaintext in base64, or null. */
    fun openSealedBox(ciphertextBase64: String): String?

    /** A Keychain item of the app's own (device token, manage secret, ...); null if absent. */
    fun readItem(key: String): String?

    /** Stores [value], or deletes the item when null. */
    fun writeItem(key: String, value: String?)
}
