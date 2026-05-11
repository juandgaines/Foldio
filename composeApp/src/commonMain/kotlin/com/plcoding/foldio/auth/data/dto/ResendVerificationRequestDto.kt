package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/verify/resend`. Always returns 204 regardless of
 * whether the email is unknown, pending, or already verified — the server preserves
 * no-enumeration by design.
 */
@Serializable
internal data class ResendVerificationRequestDto(
    val email: String,
)
