package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.test.TestDispatcherProvider
import kotlinx.coroutines.test.runTest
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

    /**
     * UPG-001-001 + ADR-037 — the full password → keys chain on the real KDF. androidApp's
     * `PasswordKdfTest` pins the same vectors on Android; matching both is what lets an
     * account registered on one platform sign in on the other. The second password covers
     * 2- and 4-byte UTF-8 sequences.
     */
    @Test
    fun `derive yields the cross-platform known-answer keys`() = runTest {
        val kdf = PasswordKdf(TestDispatcherProvider())
        val params = KdfParams(salt = ByteArray(KdfParams.SALT_BYTES) { it.toByte() })

        val ascii = kdf.derive("correct horse battery staple", params)
        val unicode = kdf.derive("contraseña-ñ-ü-🔐", params)

        assertEquals("9c54795894564bc3e6295fa86bbd101a68acfa895b3074b4f20969fefbc54084", ascii.authKey.toHex())
        assertEquals("70981ead838776a0e13d5fee8772a36de53930ea242cb35acccb930fd1edd5ef", ascii.wrappingKey.toHex())
        assertEquals("4d295cb9edae9d816ca213920e734ba4c753838be9b32384268577bde2f3edb6", unicode.authKey.toHex())
        assertEquals("2ee22cd6642b9ed62cdf5a35431e41c1d3f7cb0568d75fc942acab2cd31f8538", unicode.wrappingKey.toHex())
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
