package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/register`.
 *
 * All `*Key` / `salt` / `wrappedMasterKey` fields are base64-encoded byte arrays on
 * the wire. The repository performs the encoding from the raw bytes returned by
 * [com.plcoding.foldio.core.domain.crypto.PasswordKdf] before constructing this DTO.
 *
 * `authKey` is `SHA-256` of the Argon2id output (hashed client-side so the raw
 * derivation never reaches server memory), base64-encoded. The server applies a
 * second `SHA-256` and stores only that digest plus the `wrappedMasterKey` blob —
 * it never sees the user's password or the master key bytes.
 */
@Serializable
internal data class RegisterRequestDto(
    val email: String,
    val authKey: String,
    val salt: String,
    val kdfFunction: String,
    val kdfMemoryKb: Int,
    val kdfIterations: Int,
    val kdfParallelism: Int,
    val wrappedMasterKey: String,
)
