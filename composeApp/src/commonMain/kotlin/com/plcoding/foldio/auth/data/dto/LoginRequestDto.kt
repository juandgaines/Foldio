package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/login`. `authKey` is the 32-byte Argon2id output the
 * client derived after calling `POST /auth/params`, base64-encoded. The server
 * compares `SHA-256(authKey)` against its stored hash; the user's password never
 * leaves the device.
 */
@Serializable
internal data class LoginRequestDto(
    val email: String,
    val authKey: String,
)
