package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthInfo

/**
 * Maps the raw [TokenResponseDto] returned by the backend into the domain-level
 * [AuthInfo]. Kept internal so the DTO never leaks past the data layer boundary.
 */
internal fun TokenResponseDto.toAuthInfo(): AuthInfo = AuthInfo(
    accessToken = accessToken,
    refreshToken = refreshToken,
    userId = userId,
)
