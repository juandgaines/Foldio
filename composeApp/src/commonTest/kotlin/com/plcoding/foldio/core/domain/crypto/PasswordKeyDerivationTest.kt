package com.plcoding.foldio.core.domain.crypto

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Known-answer vectors for the ADR-037 derivation chain. The expected values were
 * computed outside the codebase (OpenSSL 3 and Python's `hmac`), so a bug here can't
 * agree with itself.
 */
class PasswordKeyDerivationTest {

    @Test
    fun `hkdfSha256 matches RFC 5869 test case 3`() {
        // A.3: 22 bytes of 0x0b, empty salt and info. Our output is the first 32 bytes of its 42-byte OKM.
        val okm = hkdfSha256(ikm = ByteArray(22) { 0x0b }, info = "")

        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d", okm.toHex())
    }

    @Test
    fun `fromSeed splits the seed into the pinned authKey and wrappingKey`() {
        val keys = PasswordDerivedKeys.fromSeed(ByteArray(32) { it.toByte() })

        assertEquals("b19c33728bb9f09dde48a6f8264a6eb7f5af61e0469b4575647659a77f95d817", keys.authKey.toHex())
        assertEquals("abe78b0e4532cf569c870e3520f47aed131f99cf1f374772d0c293cc28edaf57", keys.wrappingKey.toHex())
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
