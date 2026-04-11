package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class PasswordResetRequestDto(
    val email: String,
)
