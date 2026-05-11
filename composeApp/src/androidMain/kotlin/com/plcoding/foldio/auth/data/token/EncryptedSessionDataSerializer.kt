package com.plcoding.foldio.auth.data.token

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import java.io.InputStream
import java.io.OutputStream

/**
 * `DataStore<SessionData>` serializer that JSON-encodes the entire
 * [SessionData] then wraps the resulting bytes in [CryptoProvider]'s
 * Keystore-backed AES-256-CBC envelope before writing to disk.
 *
 * FIX-LOOP-7 plan (2b) — replaces the legacy per-field encryption in
 * `SecureTokenStorage.android.kt` (4 encrypt calls per save, 4 Preferences
 * string keys, each with its own IV+ciphertext). One blob, one cipher
 * envelope, one write.
 *
 * Layout on disk: `IV (16 bytes) ‖ AES-256-CBC(PKCS7) ciphertext` — same
 * as everything else CryptoProvider produces. Read path reverses that and
 * deserialises the plaintext JSON via [SessionData.Json].
 *
 * On any failure during read (corrupted ciphertext, wrong key, malformed
 * JSON), the serializer returns [SessionData.EMPTY] rather than throwing.
 * This matches the legacy per-field behaviour where a decrypt failure
 * surfaced as a `null` getter and the user was treated as "logged out" —
 * defensive against partial corruption from an OS-level crash mid-write.
 */
internal class EncryptedSessionDataSerializer(
    private val cryptoProvider: CryptoProvider,
) : Serializer<SessionData> {

    override val defaultValue: SessionData = SessionData.EMPTY

    override suspend fun readFrom(input: InputStream): SessionData {
        val ciphertext = input.readBytes()
        if (ciphertext.isEmpty()) return SessionData.EMPTY
        return try {
            val plaintext = cryptoProvider.decrypt(ciphertext)
            SessionData.Json.decodeFromString<SessionData>(plaintext.decodeToString())
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: SerializationException) {
            // Malformed JSON — never seen in production but mathematically
            // possible if the AES key was rotated without rewriting the blob.
            // Fall back to EMPTY so DataStore doesn't loop on a corrupt file.
            SessionData.EMPTY
        } catch (_: CorruptionException) {
            SessionData.EMPTY
        } catch (_: Throwable) {
            // CryptoProvider.decrypt() can throw a wide variety of
            // GeneralSecurityException subtypes. Same fallback applies — the
            // user will be treated as logged out and re-login on next attempt.
            SessionData.EMPTY
        }
    }

    override suspend fun writeTo(t: SessionData, output: OutputStream) {
        val json = SessionData.Json.encodeToString(t)
        val ciphertext = cryptoProvider.encrypt(json.encodeToByteArray())
        output.write(ciphertext)
    }
}
