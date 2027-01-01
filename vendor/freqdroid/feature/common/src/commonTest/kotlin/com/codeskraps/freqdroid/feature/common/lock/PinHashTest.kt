package com.codeskraps.freqdroid.feature.common.lock

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PinHashTest {

    private fun ByteArray.hex() = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** The published PBKDF2-HMAC-SHA256 test vectors (RFC 7914 §11 and the RFC 6070 inputs). */
    @Test
    fun pbkdf2MatchesThePublishedVectors() {
        fun derive(p: String, s: String, c: Int, len: Int) =
            PinHash.pbkdf2Sha256(p.encodeToByteArray(), s.encodeToByteArray(), c, len).hex()
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", derive("password", "salt", 1, 32))
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43", derive("password", "salt", 2, 32))
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", derive("password", "salt", 4096, 32))
        assertEquals(
            "348c89dbcbd32b2f32d814b8116e84cf2b17347ebc1800181c4e2a1fb8dd53e1c635518c7dac47e9",
            derive("passwordPASSWORDpassword", "saltSALTsaltSALTsaltSALTsaltSALTsalt", 4096, 40)
        )
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            derive("passwd", "salt", 1, 64)
        )
    }

    @Test
    fun aStoredPinChecksAndOthersDont() {
        val stored = PinHash.create("482913", iterations = 1_000)
        assertTrue(PinHash.matches("482913", stored))
        assertFalse(PinHash.matches("482914", stored))
        assertFalse(PinHash.matches("", stored))
        assertFalse(stored.contains("482913"), "never the PIN itself")
    }

    @Test
    fun theSameKeepsADifferentSaltEachTime() {
        assertNotEquals(PinHash.create("111111", iterations = 10), PinHash.create("111111", iterations = 10))
    }

    @Test
    fun aRecordThatIsntOursNeverMatches() {
        assertFalse(PinHash.matches("123456", ""))
        assertFalse(PinHash.matches("123456", "123456"))
        assertFalse(PinHash.matches("123456", "pbkdf2-sha256\$x\$00\$00"))
        assertFalse(PinHash.matches("123456", "pbkdf2-sha256\$10\$zz\$00"))
    }
}
