package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/login`. `authKey` is `SHA-256` of the 32-byte
 * Argon2id output (derived after calling `POST /auth/params`), base64-encoded —
 * the client hashes client-side so the raw Argon2id output never reaches server
 * memory. The server applies a second `SHA-256` before comparing against its
 * stored hash; the user's password never leaves the device.
 */
@Serializable
internal data class LoginRequestDto(
    val email: String,
    val authKey: String,
)
