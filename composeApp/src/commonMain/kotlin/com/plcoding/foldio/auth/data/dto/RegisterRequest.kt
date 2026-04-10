package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class RegisterRequest(
    val email: String,
    val password: String,
)
