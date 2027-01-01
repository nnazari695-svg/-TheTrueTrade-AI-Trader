package com.codeskraps.freqdroid.core.notifications.fcm

import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid

/**
 * NaCl sealed-box wrappers (X25519 + XSalsa20-Poly1305).
 * Byte-compatible with the FreqDroid push relay's pynacl.SealedBox.
 *
 * Sealed-box layout: [ephemeral_pubkey (32B)] [ciphertext] [Poly1305 tag (16B)] -> 48B overhead.
 */
class FcmCrypto {

    private val lazy = LazySodiumAndroid(SodiumAndroid())

    /** Generate an X25519 keypair. Both keys are 32 bytes. */
    fun generateKeyPair(): KeyPair {
        val pub = ByteArray(SEALED_BOX_PUBLICKEYBYTES)
        val sec = ByteArray(SEALED_BOX_SECRETKEYBYTES)
        check(lazy.cryptoBoxKeypair(pub, sec)) { "cryptoBoxKeypair failed" }
        return KeyPair(pub = pub, sec = sec)
    }

    /**
     * Decrypt a sealed-box ciphertext with [secretKey] (the recipient's private key).
     * The matching public key must have been used to seal.
     *
     * @return plaintext bytes, or null if decryption failed (wrong key, tampered).
     */
    fun openSealedBox(ciphertext: ByteArray, secretKey: ByteArray, publicKey: ByteArray): ByteArray? {
        if (ciphertext.size <= SEALED_BOX_OVERHEAD) return null
        val plaintextLen = ciphertext.size - SEALED_BOX_OVERHEAD
        val plaintext = ByteArray(plaintextLen)
        val ok = lazy.cryptoBoxSealOpen(
            plaintext,
            ciphertext,
            ciphertext.size.toLong(),
            publicKey,
            secretKey
        )
        return if (ok) plaintext else null
    }

    data class KeyPair(val pub: ByteArray, val sec: ByteArray) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is KeyPair) return false
            return pub.contentEquals(other.pub) && sec.contentEquals(other.sec)
        }
        override fun hashCode(): Int = 31 * pub.contentHashCode() + sec.contentHashCode()
    }

    companion object {
        const val SEALED_BOX_PUBLICKEYBYTES = 32
        const val SEALED_BOX_SECRETKEYBYTES = 32
        // 32B ephemeral pubkey + 16B Poly1305 tag
        const val SEALED_BOX_OVERHEAD = 48
    }
}
