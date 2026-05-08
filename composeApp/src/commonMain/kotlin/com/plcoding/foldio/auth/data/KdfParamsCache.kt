package com.plcoding.foldio.auth.data

import com.plcoding.foldio.core.domain.crypto.KdfParams

/**
 * Persistent cache for the user's per-account [KdfParams] (FIX-LOOP-4 / EXT-004).
 *
 * The Argon2id parameters and the per-user salt are **public, non-sensitive data** —
 * they are returned by the server's `/auth/params` endpoint to anyone who asks for
 * a given email, and they're embedded in the registration request as plaintext.
 * Holding them in memory only means we re-fetch on every cold start, which both
 * adds a network round-trip to the login critical path (~200-500ms) and keeps a
 * derivable salt in heap longer than necessary.
 *
 * Caching them in plain on-device storage (Android `DataStore<Preferences>`,
 * iOS `NSUserDefaults`) is the correct trust class:
 *  - Encrypted at rest by the OS (full-disk encryption / data protection class C
 *    on iOS, file-system encryption on Android).
 *  - Wiped on app uninstall — matches the auth-token / SyncPreferences semantics.
 *  - **Not** wrapped under a hardware key — that protection class is reserved for
 *    secrets (master key bytes go to [com.plcoding.foldio.core.domain.crypto.MasterKeyStore],
 *    access tokens go to [com.plcoding.foldio.auth.data.token.SecureTokenStore]).
 *
 * The reviewer's framing (PR #38 AuthRepositoryImpl.kt:128 external review):
 *
 * > "An in-memory separated container for master key shouldn't be the first option.
 * > Session manager in the other hand can receive this and split them in sensitive
 * > data to be stored in either KeyStore or Keychain and non-sensitive public
 * > data in argon2id in plain data storage."
 *
 * Three orthogonal stores, three different protection classes:
 *
 * | Data | Store | Protection |
 * |---|---|---|
 * | Access / refresh tokens | `SecureTokenStore` | Encrypted + Keystore-wrapped key (Android) / Keychain (iOS) |
 * | Master key (32 bytes) | `MasterKeyStore` | Hardware-backed AES-GCM, optionally biometric-gated |
 * | KDF params + salt (16 + ~24 bytes) | `KdfParamsCache` (this file) | Plain `DataStore` / `NSUserDefaults`, OS-encrypted at rest |
 *
 * Lifecycle:
 *  - `register()` writes a fresh entry on 202 PENDING_VERIFICATION.
 *  - `login()` reads the cache before calling `/auth/params`; on hit it skips the
 *    network round-trip entirely. On miss it falls back to the network and writes
 *    the response into the cache.
 *  - `confirmPasswordChange()` clears the entry — the salt rotates, so the cached
 *    one becomes invalid.
 *  - `SessionManager.clearSession()` clears the entry for the current email so
 *    logout / token reuse / inactivity expiry leaves no per-account residue.
 *
 * Keyed by **email**: a single device may hold cached params for multiple
 * accounts (the user signs in to a personal account, then a work one) and we
 * key the entries on email so each lookup is bounded.
 */
interface KdfParamsCache {

    /**
     * Returns the cached [KdfParams] for [email], or `null` if no entry exists.
     *
     * Implementations are best-effort: a corrupted entry returns `null` (and the
     * caller falls through to the network) rather than throwing — losing the cache
     * is never fatal.
     */
    suspend fun get(email: String): KdfParams?

    /**
     * Persists [params] under [email]. Replaces any existing entry. Best-effort —
     * a write failure does not propagate; the cache is degraded for that email
     * until the next successful write.
     */
    suspend fun put(email: String, params: KdfParams)

    /**
     * Removes the entry for [email]. Safe when no entry exists. Called by
     * `confirmPasswordChange` (salt rotation) and `SessionManager.clearSession`
     * (logout / token reuse / inactivity).
     */
    suspend fun remove(email: String)

    /**
     * Drops every cached entry. Used by full-app reset paths and by tests.
     */
    suspend fun clearAll()
}
