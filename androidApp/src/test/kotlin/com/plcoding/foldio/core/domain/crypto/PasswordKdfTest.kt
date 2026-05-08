package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * EXT-009 — `PasswordKdf` now takes a `DispatcherProvider` constructor arg.
 * The Argon2id derivation tests don't need test-clock control (they assert
 * crypto outputs, not timing), so a sensible default that uses real dispatchers
 * keeps the surface change minimal. `Dispatchers.Default` matches the previous
 * behaviour these tests had.
 */
private object DefaultDispatcherProvider : DispatcherProvider {
    override val main: CoroutineDispatcher get() = Dispatchers.Default
    override val io: CoroutineDispatcher get() = Dispatchers.IO
    override val default: CoroutineDispatcher get() = Dispatchers.Default
}

/**
 * Android-only tests for [PasswordKdf]. Lives in `androidUnitTest` because
 * BouncyCastle (the Argon2id implementation backing the Android actual) is JVM
 * only. The iOS actual delegates to libsodium and is covered separately at the
 * platform layer once the Clibsodium link is unblocked.
 *
 * The tests below exercise the **public PasswordKdf contract** through the
 * Android actual — i.e. `derive`, `wrapMasterKey`, `unwrapMasterKey`, and
 * `generateSalt`. They do not pin the underlying Argon2id implementation; they
 * only assert the documented properties (determinism, domain-separated salts,
 * round-trip wrap/unwrap, GCM tamper detection) that the rest of the auth
 * layer depends on.
 *
 * NOTE: the Argon2id calls below use the canonical [KdfParams] memory + iteration
 * counts (64 MB, 3 iterations). Each `derive(...)` runs ≈500ms–2s on a
 * developer-grade machine; these tests are intentionally few and the per-test
 * derive count is kept small so the suite stays runnable on CI.
 *
 * TODO: enable an iOS twin once `:composeApp:iosSimulatorArm64Test` runs and
 * verify the byte-identical determinism property that lets the wrappedMasterKey
 * be device-portable (see UPG-001-001 cross-platform vector).
 */
class PasswordKdfTest {

    /**
     * UPG-001-001 — KDF determinism. The same `(password, salt, params)` tuple
     * MUST yield byte-identical 32-byte outputs on every call. Otherwise the
     * wrappedMasterKey returned by the server cannot be unwrapped on subsequent
     * logins.
     */
    @Test
    fun `derive with same inputs returns identical 32 byte output`() = runTest {
        val kdf = PasswordKdf(DefaultDispatcherProvider)
        val params = KdfParams(salt = ByteArray(KdfParams.SALT_BYTES) { it.toByte() })

        val first = kdf.derive(password = "correct horse battery staple", params = params)
        val second = kdf.derive(password = "correct horse battery staple", params = params)

        assertEquals(KdfParams.OUTPUT_BYTES, first.size)
        assertEquals(KdfParams.OUTPUT_BYTES, second.size)
        assertTrue(first.contentEquals(second), "derive must be deterministic")
    }

    /**
     * UPG-001-002 — Domain-separated salts. Two derivations using the same
     * password under salts that differ in only one bit (the XOR-flip scheme used
     * by `AuthRepositoryImpl.forWrappingKey()`) must produce outputs that differ
     * in MOST bits. We assert hamming distance > 100 on a 32-byte (256-bit)
     * output — random outputs are expected to differ in ≈128 bits, so the
     * threshold is conservative.
     */
    @Test
    fun `derive with one bit salt difference produces nearly random outputs`() = runTest {
        val kdf = PasswordKdf(DefaultDispatcherProvider)
        val saltA = ByteArray(KdfParams.SALT_BYTES) { it.toByte() }
        val saltB = saltA.copyOf().apply { this[0] = (this[0].toInt() xor 0x01).toByte() }
        val paramsA = KdfParams(salt = saltA)
        val paramsB = KdfParams(salt = saltB)

        val a = kdf.derive(password = "p@ssw0rd!", params = paramsA)
        val b = kdf.derive(password = "p@ssw0rd!", params = paramsB)

        assertFalse(a.contentEquals(b), "outputs must differ across salts")
        assertTrue(
            hammingDistanceBits(a, b) > 100,
            "outputs must differ in most bits across domain-separated salts",
        )
    }

    /**
     * UPG-001-003 — `generateSalt()` returns 16 cryptographically random bytes.
     * Two successive calls must differ; the result must not be all zero. We
     * also reject the trivial "every byte equal" pattern, which would betray
     * a broken random source.
     */
    @Test
    fun `generateSalt returns 16 random bytes that differ across calls`() {
        val kdf = PasswordKdf(DefaultDispatcherProvider)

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
        val kdf = PasswordKdf(DefaultDispatcherProvider)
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
        val kdf = PasswordKdf(DefaultDispatcherProvider)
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
        val kdf = PasswordKdf(DefaultDispatcherProvider)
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
        val kdf = PasswordKdf(DefaultDispatcherProvider)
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
        val kdf = PasswordKdf(DefaultDispatcherProvider)

        val a = kdf.generateMasterKey()
        val b = kdf.generateMasterKey()

        assertEquals(MasterKey.BYTES, a.copyBytes().size)
        assertNotEquals(a, b, "successive generated master keys must differ")
    }

    private fun hammingDistanceBits(a: ByteArray, b: ByteArray): Int {
        require(a.size == b.size)
        var diff = 0
        for (i in a.indices) {
            diff += Integer.bitCount((a[i].toInt() xor b[i].toInt()) and 0xFF)
        }
        return diff
    }
}
