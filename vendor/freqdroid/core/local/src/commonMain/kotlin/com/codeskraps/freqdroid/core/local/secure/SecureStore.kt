package com.codeskraps.freqdroid.core.local.secure

/**
 * Small key-value store for secrets, encrypted at rest by the platform:
 * - Android: `AndroidKeystoreSecureStore`, AES-GCM under a non-exportable Android
 *   Keystore key, ciphertext in the `freqdroid_secrets` prefs file.
 * - iOS: `IosKeychainSecureStore`, Keychain generic passwords,
 *   `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`.
 *
 * Bound in each app's `platformModule()`, next to `DatabaseDriverFactory`. The web
 * app keeps its in-memory data sources and doesn't use this.
 *
 * Implementations never throw from [read]: a secret that can't be decrypted
 * comes back as [SecretRead.Unreadable], so a lost key never crashes the app.
 * [write] and [delete] throw when the platform store fails.
 */
interface SecureStore {
    fun read(key: String): SecretRead
    fun write(key: String, value: String)
    fun delete(key: String)
}

sealed interface SecretRead {
    data class Value(val value: String) : SecretRead {
        override fun toString(): String = "Value(***)"
    }

    /** Nothing stored under the key. */
    data object Missing : SecretRead

    /**
     * Something is stored but can't be decrypted, e.g. the Keystore key didn't
     * survive a restore, or the Keychain is locked before first unlock.
     */
    data object Unreadable : SecretRead
}

fun SecretRead.valueOrNull(): String? = (this as? SecretRead.Value)?.value
