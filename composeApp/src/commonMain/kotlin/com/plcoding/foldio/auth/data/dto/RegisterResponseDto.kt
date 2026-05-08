package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body for `POST /auth/register`. Returns 202 Accepted with a single
 * `status` field set to `PENDING_VERIFICATION` — the account exists but cannot log
 * in until the email link is consumed.
 */
@Serializable
internal data class RegisterResponseDto(
    val status: String,
)
