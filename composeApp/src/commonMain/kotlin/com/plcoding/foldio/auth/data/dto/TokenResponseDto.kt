package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body for `POST /auth/register`, `POST /auth/login` and `POST /auth/refresh`
 * (all return the same `TokenDto` envelope — see docs/backend-api/00-overview.md).
 *
 * The server also sends `onboardingCompleted`, but the client relies on a device-local
 * flag in [com.plcoding.foldio.core.preferences.OnboardingPreferences] instead
 * (AC-001-059), so the field is omitted here and ignored via `Json { ignoreUnknownKeys
 * = true }` in [com.plcoding.foldio.core.data.network.createHttpClient].
 *
 * DTO is internal to the data layer; callers consume the mapped domain [com.plcoding.foldio.auth.domain.AuthInfo].
 */
@Serializable
internal data class TokenResponseDto(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
)
