package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider

/**
 * Platform-backed Argon2id key derivation + AES-256-GCM master-key wrapping.
 *
 * Two responsibilities live on this contract because both are pure crypto primitives
 * driven by the same KDF parameters:
 *
 * - [derive]: takes the user's plaintext password + a [KdfParams] bundle and returns
 *   a 32-byte derived key. Used to produce both the `authKey` (sent to the server)
 *   and the wrapping key (used to wrap/unwrap the [MasterKey]). Domain separation is
 *   the caller's responsibility — call [derive] twice with two different salts to get
 *   two non-overlapping outputs.
 *
 * - [wrapMasterKey] / [unwrapMasterKey]: AES-256-GCM with a 12-byte random IV; the
 *   resulting 60-byte blob layout is documented on [WrappedMasterKey].
 *
 * - [generateSalt] / [generateMasterKey]: cryptographically secure random bytes for
 *   client-generated material at registration / password change time.
 *
 * ## Implementation requirements (actuals MUST honor these)
 *
 * - Argon2id implementation must be **constant-time** and audited (e.g. libsodium,
 *   BouncyCastle 1.66+). Hand-rolled implementations are not acceptable.
 * - [derive] is CPU-intensive (≈500ms–2s on mid-range devices). Actuals MUST dispatch
 *   the work via the injected [DispatcherProvider]'s `default` dispatcher — the
 *   function is `suspend` so callers can call it from a ViewModel without blocking
 *   the main thread (UPG-001-006, PERF-002, EXT-009).
 * - Random sources for [generateSalt] / [generateMasterKey] / IV inside
 *   [wrapMasterKey] MUST be cryptographically secure (`SecureRandom` on JVM,
 *   `SecRandomCopyBytes` on Apple platforms).
 * - Sensitive intermediate buffers (the password as bytes, the derived key bytes
 *   before they reach [MasterKey]) SHOULD be zeroed after use where the platform
 *   permits (best-effort).
 */
expect open class PasswordKdf(dispatchers: DispatcherProvider) {

    open suspend fun derive(password: String, params: KdfParams): ByteArray

    open suspend fun wrapMasterKey(
        masterKey: MasterKey,
        wrappingKey: ByteArray,
    ): WrappedMasterKey

    open suspend fun unwrapMasterKey(
        wrapped: WrappedMasterKey,
        wrappingKey: ByteArray,
    ): MasterKey

    open fun generateSalt(): ByteArray

    open fun generateMasterKey(): MasterKey
}
