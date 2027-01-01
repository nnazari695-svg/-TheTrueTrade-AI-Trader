@file:Suppress("DEPRECATION")

package com.codeskraps.freqdroid.core.notifications.fcm

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.github.aakira.napier.Napier
import java.security.KeyStore

// androidx.security:security-crypto 1.1.0 deprecated EncryptedSharedPreferences
// and MasterKey with no drop-in successor; the official path is Android Keystore
// + plain SharedPreferences, which would invalidate the on-disk format. Keeping
// the deprecated API until a migration is worth shipping.
class FcmKeyStore(context: Context, private val crypto: FcmCrypto) : PushKeyStore {

    // Built at app start (FcmCoordinator is createdAtStart). If the file outlived
    // its Keystore master key, e.g. after a restore from an older backup, opening it
    // throws, and the app would crash-loop. The relay registration it holds is then
    // lost anyway, so recreate the file; the user registers afresh (Register & Save).
    private val prefs: SharedPreferences = openWithRecovery(
        open = { open(context) },
        resets = listOf(
            { context.deleteSharedPreferences(FILE_NAME) },
            {
                // The master key itself may be unusable: drop it too.
                runCatching {
                    KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                        .deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                }
                context.deleteSharedPreferences(FILE_NAME)
            },
        ),
        onReset = { attempt, e ->
            Napier.w("FcmKeyStore: unreadable $FILE_NAME, recreating (attempt $attempt)", e)
        },
    )

    private fun open(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /** Returns the existing keypair, generating + persisting one on first call. */
    fun getOrCreateKeyPair(): FcmCrypto.KeyPair {
        val pubB64 = prefs.getString(KEY_PUB, null)
        val secB64 = prefs.getString(KEY_SEC, null)
        if (pubB64 != null && secB64 != null) {
            return FcmCrypto.KeyPair(
                pub = Base64.decode(pubB64, Base64.NO_WRAP),
                sec = Base64.decode(secB64, Base64.NO_WRAP),
            )
        }
        val kp = crypto.generateKeyPair()
        prefs.edit()
            .putString(KEY_PUB, Base64.encodeToString(kp.pub, Base64.NO_WRAP))
            .putString(KEY_SEC, Base64.encodeToString(kp.sec, Base64.NO_WRAP))
            .apply()
        return kp
    }

    override fun publicKeyBase64(): String =
        Base64.encodeToString(getOrCreateKeyPair().pub, Base64.NO_WRAP)

    override fun openSealedBox(ciphertext: ByteArray): ByteArray? {
        val keypair = getOrCreateKeyPair()
        return crypto.openSealedBox(ciphertext, keypair.sec, keypair.pub)
    }

    override var deviceToken: String?
        get() = prefs.getString(KEY_DEVICE_TOKEN, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_DEVICE_TOKEN) else putString(KEY_DEVICE_TOKEN, value)
            }.apply()
        }

    override var manageSecret: String?
        get() = prefs.getString(KEY_MANAGE_SECRET, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_MANAGE_SECRET) else putString(KEY_MANAGE_SECRET, value)
            }.apply()
        }

    override var lastRegisteredFcmToken: String?
        get() = prefs.getString(KEY_LAST_FCM, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_LAST_FCM) else putString(KEY_LAST_FCM, value)
            }.apply()
        }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val FILE_NAME = "freqdroid_fcm"
        private const val KEY_PUB = "pub"
        private const val KEY_SEC = "sec"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val KEY_LAST_FCM = "last_fcm_token"
        private const val KEY_MANAGE_SECRET = "manage_secret"
    }
}
