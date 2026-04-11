package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class PasswordResetConfirmRequest(
    val token: String,
    val newPassword: String,
)
