package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/password-change/confirm` (phase 2 of 2).
 * Sessionless — the token from the email link is the sole credential. On success
 * the server promotes the staged bundle and revokes every refresh token for the
 * user.
 */
@Serializable
internal data class PasswordChangeConfirmRequestDto(
    val token: String,
)
