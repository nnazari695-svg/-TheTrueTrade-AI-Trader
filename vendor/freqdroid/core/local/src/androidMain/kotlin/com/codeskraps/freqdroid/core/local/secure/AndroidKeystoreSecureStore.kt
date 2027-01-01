package com.codeskraps.freqdroid.core.local.secure

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM under a non-exportable Android Keystore key. Ciphertext goes into
 * the plain `freqdroid_secrets` prefs file as `v1:<iv>:<ciphertext+tag>`.
 *
 * The prefs file is kept out of backups and device transfer (see the app's
 * backup rules): without the Keystore key it could never be decrypted. If the key
 * is gone anyway, its entries are dropped and read as [SecretRead.Unreadable]
 * instead of throwing, and the next [write] creates a fresh key.
 *
 * Decrypted values are cached in memory, because a Keystore operation is an IPC
 * call and bots are read on every sync loop.
 */
class AndroidKeystoreSecureStore(context: Context) : SecureStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cache = ConcurrentHashMap<String, String>()
    private val keyLock = Any()

    override fun read(key: String): SecretRead {
        cache[key]?.let { return SecretRead.Value(it) }
        val stored = prefs.getString(key, null) ?: return SecretRead.Missing
        val secretKey = try {
            loadKey()
        } catch (_: Exception) {
            return SecretRead.Unreadable // Keystore hiccup: keep the entries
        } ?: run {
            // Nothing in the file can be decrypted without the key.
            clearAll()
            return SecretRead.Unreadable
        }
        return try {
            val plain = decrypt(secretKey, stored)
            cache[key] = plain
            SecretRead.Value(plain)
        } catch (_: AEADBadTagException) {
            // Encrypted under another key: it will never decrypt.
            prefs.edit().remove(key).commit()
            SecretRead.Unreadable
        } catch (_: IllegalArgumentException) {
            // Malformed entry.
            prefs.edit().remove(key).commit()
            SecretRead.Unreadable
        } catch (_: Exception) {
            // Possibly a transient Keystore failure; keep the entry and try again later.
            SecretRead.Unreadable
        }
    }

    override fun write(key: String, value: String) {
        val encoded = try {
            encrypt(loadOrCreateKey(), value)
        } catch (e: GeneralSecurityException) {
            if (e !is InvalidKeyException && e !is UnrecoverableKeyException) throw e
            // The key exists but is unusable; start over with a new one.
            resetKey()
            encrypt(loadOrCreateKey(), value)
        }
        check(prefs.edit().putString(key, encoded).commit()) { "Could not save secret" }
        cache[key] = value
    }

    override fun delete(key: String) {
        cache.remove(key)
        prefs.edit().remove(key).commit()
    }

    private fun encrypt(secretKey: SecretKey, value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey) // Keystore picks a random IV
        val ciphertext = cipher.doFinal(value.encodeToByteArray())
        return "$FORMAT_V1:${b64(cipher.iv)}:${b64(ciphertext)}"
    }

    private fun decrypt(secretKey: SecretKey, stored: String): String {
        val parts = stored.split(':')
        require(parts.size == 3 && parts[0] == FORMAT_V1) { "Unknown secret format" }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext).decodeToString()
    }

    /**
     * Null when the key doesn't exist (never created, or lost with a restore).
     * Throws when the Keystore itself fails, which may be transient.
     */
    private fun loadKey(): SecretKey? = synchronized(keyLock) {
        val ks = keyStore()
        if (!ks.containsAlias(KEY_ALIAS)) null else ks.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun loadOrCreateKey(): SecretKey = synchronized(keyLock) {
        loadKey()?.let { return it }
        // Entries written under a previous key are undecryptable from here on.
        clearAll()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        generator.generateKey()
    }

    private fun resetKey() = synchronized(keyLock) {
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
        clearAll()
    }

    private fun clearAll() {
        cache.clear()
        prefs.edit().clear().commit()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        /** Excluded from backup in app/src/main/res/xml/backup_rules*.xml. */
        const val PREFS_NAME = "freqdroid_secrets"
        private const val KEY_ALIAS = "freqdroid_secrets_v1"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val FORMAT_V1 = "v1"
    }
}
