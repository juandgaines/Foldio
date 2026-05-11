package com.plcoding.foldio.auth.data.token

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The atomic session record persisted by [SecureTokenStore] implementations.
 *
 * FIX-LOOP-7 plan (2b) — previously each field was encrypted-and-stored
 * individually (Android: 4 Preferences string keys with 4 IV+ciphertext
 * blobs; iOS: 4 separate `kSecClassGenericPassword` items). The atomic
 * write/read invariant ("all four values represent the same session") was
 * enforced at the API surface but the storage layer could end up with 3 of
 * 4 fields landed on a crash.
 *
 * Modelling the session as one `@Serializable` data class means:
 *  - 1 encrypt + 1 write per save (down from 4).
 *  - 1 read + 1 decrypt per load.
 *  - Atomicity becomes "write-or-not" — partial corruption is no longer a
 *    representable state.
 *  - Adding a new field is an additive data class change with a
 *    backwards-compatible default (lenient JSON parse below).
 *
 * The serialised form is JSON (UTF-8 bytes). Android wraps the JSON bytes
 * in `CryptoProvider.encrypt()` before writing to a `DataStore<SessionData>`;
 * iOS writes the JSON bytes as a single Keychain item (Keychain provides the
 * encryption at rest via the OS class key).
 */
@Serializable
data class SessionData(
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val email: String = "",
) {
    /**
     * Treat all-empty as "no session" — call sites convert empty strings to
     * `null` at the SecureTokenStore boundary so the rest of the auth flow
     * keeps using nullable getters.
     */
    val isEmpty: Boolean
        get() = accessToken.isEmpty() &&
            refreshToken.isEmpty() &&
            userId.isEmpty() &&
            email.isEmpty()

    companion object {
        val EMPTY = SessionData()

        /**
         * Shared `Json` instance — `ignoreUnknownKeys` so a forward-rolled
         * payload (extra field added in a newer build) doesn't blow up an
         * older binary. `encodeDefaults = true` so all four fields are
         * always present in the serialised form (no implicit nulls).
         */
        val Json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
