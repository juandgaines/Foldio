package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.data.coroutines.StandardDispatcherProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.fail

/**
 * Android-only tests for [PasswordKdf]. Lives in `androidUnitTest` because
 * BouncyCastle (the Argon2id implementation backing the Android actual) is JVM
 * only. The iOS twin of the `derive` vectors is `PasswordKeyDerivationTest` in
 * composeApp's commonTest, which runs on the iOS simulator.
 *
 * The tests below exercise the **public PasswordKdf contract** through the
 * Android actual — i.e. `derive`, `wrapMasterKey`, `unwrapMasterKey`, and
 * `generateSalt`. `derive` is pinned to known-answer vectors (ADR-037); the rest
 * assert the documented properties (round-trip wrap/unwrap, GCM tamper detection)
 * that the rest of the auth layer depends on.
 *
 * NOTE: the Argon2id calls below use the canonical [KdfParams] memory + iteration
 * counts (64 MB, 3 iterations). Each `derive(...)` runs ≈500ms–2s on a
 * developer-grade machine; these tests are intentionally few and the per-test
 * derive count is kept small so the suite stays runnable on CI.
 */
class PasswordKdfTest {

    /**
     * UPG-001-001 + ADR-037 — the full password → keys chain, pinned to vectors computed
     * outside the codebase (OpenSSL 3 + Python). Must match the iOS twin byte for byte,
     * or an account registered on one platform can't sign in on the other. The second
     * password covers 2- and 4-byte UTF-8 sequences.
     */
    @Test
    fun `derive yields the cross-platform known-answer keys`() = runTest {
        val kdf = PasswordKdf(StandardDispatcherProvider)
        val params = KdfParams(salt = ByteArray(KdfParams.SALT_BYTES) { it.toByte() })

        val ascii = kdf.derive("correct horse battery staple", params)
        val unicode = kdf.derive("contraseña-ñ-ü-🔐", params)

        assertEquals("9c54795894564bc3e6295fa86bbd101a68acfa895b3074b4f20969fefbc54084", ascii.authKey.toHex())
        assertEquals("70981ead838776a0e13d5fee8772a36de53930ea242cb35acccb930fd1edd5ef", ascii.wrappingKey.toHex())
        assertEquals("4d295cb9edae9d816ca213920e734ba4c753838be9b32384268577bde2f3edb6", unicode.authKey.toHex())
        assertEquals("2ee22cd6642b9ed62cdf5a35431e41c1d3f7cb0568d75fc942acab2cd31f8538", unicode.wrappingKey.toHex())
    }

    /**
     * UPG-001-003 — `generateSalt()` returns 16 cryptographically random bytes.
     * Two successive calls must differ; the result must not be all zero. We
     * also reject the trivial "every byte equal" pattern, which would betray
     * a broken random source.
     */
    @Test
    fun `generateSalt returns 16 random bytes that differ across calls`() {
        val kdf = PasswordKdf(StandardDispatcherProvider)

        val a = kdf.generateSalt()
        val b = kdf.generateSalt()

        assertEquals(KdfParams.SALT_BYTES, a.size)
        assertEquals(KdfParams.SALT_BYTES, b.size)
        assertFalse(a.contentEquals(b), "successive salts must differ")
        assertFalse(a.all { it == 0.toByte() }, "salt must not be all zero")
        assertFalse(a.all { it == a[0] }, "salt must not be a constant byte pattern")
    }

    /**
     * UPG-001-005 — `wrapMasterKey` produces exactly 60 bytes (12-byte IV +
     * 32-byte ciphertext + 16-byte GCM tag) and `unwrapMasterKey` round-trips
     * back to the original master key under the same wrapping key. Different
     * wraps of the same master key must produce different ciphertexts because
     * the IV is random — this prevents IV reuse in AES-GCM, which would be
     * catastrophic.
     */
    @Test
    fun `wrap and unwrap round trip preserves master key`() = runTest {
        val kdf = PasswordKdf(StandardDispatcherProvider)
        val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it * 7 + 1).toByte() })
        val wrappingKey = ByteArray(MasterKey.BYTES) { (it + 13).toByte() }

        val wrapped = kdf.wrapMasterKey(masterKey = masterKey, wrappingKey = wrappingKey)
        val unwrapped = kdf.unwrapMasterKey(wrapped = wrapped, wrappingKey = wrappingKey)

        assertEquals(WrappedMasterKey.BYTES, wrapped.copyBytes().size)
        assertEquals(masterKey, unwrapped)
    }

    /**
     * UPG-001-005 — distinct wraps of the same master key produce distinct
     * ciphertexts (random IVs).
     */
    @Test
    fun `wrap is non deterministic across calls due to random IV`() = runTest {
        val kdf = PasswordKdf(StandardDispatcherProvider)
        val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { it.toByte() })
        val wrappingKey = ByteArray(MasterKey.BYTES) { (it + 1).toByte() }

        val first = kdf.wrapMasterKey(masterKey, wrappingKey).copyBytes()
        val second = kdf.wrapMasterKey(masterKey, wrappingKey).copyBytes()

        assertFalse(
            first.contentEquals(second),
            "wrap output must differ across calls (random IV)",
        )
    }

    /**
     * UPG-001-005 — GCM authentication: corrupting any byte of the wrapped blob
     * causes `unwrapMasterKey` to throw. We mutate one byte in each of the
     * three regions (IV, ciphertext, tag) to confirm the AEAD check covers
     * the whole envelope.
     */
    @Test
    fun `unwrap throws when wrapped blob is corrupted`() = runTest {
        val kdf = PasswordKdf(StandardDispatcherProvider)
        val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 5).toByte() })
        val wrappingKey = ByteArray(MasterKey.BYTES) { (it + 99).toByte() }
        val wrapped = kdf.wrapMasterKey(masterKey, wrappingKey).copyBytes()

        // Mutate one byte in the IV, ciphertext, and tag respectively.
        val regions = listOf(
            "iv" to 0,
            "ciphertext" to WrappedMasterKey.IV_BYTES + 5,
            "tag" to WrappedMasterKey.IV_BYTES + WrappedMasterKey.CIPHERTEXT_BYTES + 1,
        )

        for ((label, index) in regions) {
            val tampered = wrapped.copyOf().also {
                it[index] = (it[index].toInt() xor 0xFF).toByte()
            }
            try {
                kdf.unwrapMasterKey(WrappedMasterKey(tampered), wrappingKey)
                fail("unwrap must throw when $label region is tampered")
            } catch (_: Exception) {
                // expected — GCM tag verification or padding check fails
            }
        }
    }

    /**
     * UPG-001-005 — unwrap must also fail under the wrong wrapping key, even if
     * the ciphertext + tag are pristine. This is what protects the master key
     * from being recovered if an attacker captures the wrappedMasterKey blob
     * but does not know the user's password.
     */
    @Test
    fun `unwrap fails under a different wrapping key`() = runTest {
        val kdf = PasswordKdf(StandardDispatcherProvider)
        val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 2).toByte() })
        val rightKey = ByteArray(MasterKey.BYTES) { (it + 7).toByte() }
        val wrongKey = rightKey.copyOf().apply { this[0] = (this[0].toInt() xor 0x01).toByte() }
        val wrapped = kdf.wrapMasterKey(masterKey, rightKey)

        try {
            kdf.unwrapMasterKey(wrapped, wrongKey)
            fail("unwrap must throw when wrapping key differs")
        } catch (_: Exception) {
            // expected — GCM tag verification fails
        }
    }

    /**
     * Sanity check: `generateMasterKey` returns 32 bytes and successive calls
     * differ.
     */
    @Test
    fun `generateMasterKey returns 32 random bytes that differ across calls`() {
        val kdf = PasswordKdf(StandardDispatcherProvider)

        val a = kdf.generateMasterKey()
        val b = kdf.generateMasterKey()

        assertEquals(MasterKey.BYTES, a.copyBytes().size)
        assertNotEquals(a, b, "successive generated master keys must differ")
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
