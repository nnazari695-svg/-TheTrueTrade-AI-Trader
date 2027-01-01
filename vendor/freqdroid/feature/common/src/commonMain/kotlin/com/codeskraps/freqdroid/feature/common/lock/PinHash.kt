package com.codeskraps.freqdroid.feature.common.lock

import org.kotlincrypto.macs.hmac.sha2.HmacSHA256
import org.kotlincrypto.random.CryptoRand

/**
 * App lock's PIN as it's kept: PBKDF2-HMAC-SHA256 over a random salt, never the PIN itself.
 * Stored as `pbkdf2-sha256$<iterations>$<salt hex>$<hash hex>`, so the iterations can grow
 * later and older records still check.
 *
 * A six-digit PIN has a million values, so this only slows a guesser down: what stops one in
 * the app is [AppLock]'s growing wait after wrong tries.
 */
internal object PinHash {

    private const val SCHEME = "pbkdf2-sha256"
    const val ITERATIONS = 60_000
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32

    fun create(pin: String, iterations: Int = ITERATIONS): String {
        val salt = CryptoRand.Default.nextBytes(ByteArray(SALT_BYTES))
        val hash = pbkdf2Sha256(pin.encodeToByteArray(), salt, iterations, HASH_BYTES)
        return "$SCHEME$$iterations$${salt.toHex()}$${hash.toHex()}"
    }

    /** [pin] matches [stored]; false for anything that isn't a record of ours. */
    fun matches(pin: String, stored: String): Boolean {
        // HMAC takes no empty key, and no PIN is empty.
        if (pin.isEmpty()) return false
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != SCHEME) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return false
        val salt = parts[2].hexToBytesOrNull() ?: return false
        val expected = parts[3].hexToBytesOrNull() ?: return false
        val actual = pbkdf2Sha256(pin.encodeToByteArray(), salt, iterations, expected.size)
        // Every byte compared, whatever the first difference.
        var diff = 0
        for (i in expected.indices) diff = diff or (expected[i].toInt() xor actual[i].toInt())
        return diff == 0
    }

    /** PBKDF2 (RFC 8018) with HMAC-SHA256. */
    fun pbkdf2Sha256(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        val mac = HmacSHA256(password)
        val out = ByteArray(length)
        var block = 1
        var offset = 0
        while (offset < length) {
            mac.update(salt)
            mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            var u = mac.doFinal()
            val t = u.copyOf()
            repeat(iterations - 1) {
                mac.update(u)
                u = mac.doFinal()
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            val n = minOf(t.size, length - offset)
            t.copyInto(out, offset, 0, n)
            offset += n
            block++
        }
        return out
    }

    private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun String.hexToBytesOrNull(): ByteArray? {
        if (length % 2 != 0 || isEmpty()) return null
        return ByteArray(length / 2) { i ->
            substring(2 * i, 2 * i + 2).toIntOrNull(16)?.toByte() ?: return null
        }
    }
}
