package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/params`. The server returns the salt + KDF parameters
 * the client must use to derive `authKey` for this email. For unknown emails the
 * server returns a deterministic synthetic salt to prevent timing-based enumeration.
 */
@Serializable
internal data class AuthParamsRequestDto(
    val email: String,
)
