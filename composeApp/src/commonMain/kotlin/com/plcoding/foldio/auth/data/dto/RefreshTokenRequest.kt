package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class RefreshTokenRequest(
    val refreshToken: String,
)
