package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class LogoutRequest(
    val refreshToken: String,
)
