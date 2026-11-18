package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/login`. `authKey` is the 32-byte HKDF output of the
 * client's Argon2id run after `POST /auth/params` (ADR-037), base64-encoded. The server
 * compares `SHA-256(authKey)` against its stored hash; the user's password never
 * leaves the device.
 */
@Serializable
internal data class LoginRequestDto(
    val email: String,
    val authKey: String,
)
