package com.plcoding.foldio.auth.data.mappers

import com.plcoding.foldio.auth.data.dto.AuthParamsResponseDto
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.core.domain.crypto.KdfParams

/**
 * Maps the raw [TokenResponseDto] returned by the backend into the domain-level
 * [AuthInfo]. Kept internal so the DTO never leaks past the data layer boundary.
 */
internal fun TokenResponseDto.toAuthInfo(): AuthInfo = AuthInfo(
    accessToken = accessToken,
    refreshToken = refreshToken,
    userId = userId,
)


/**
 * Maps the [AuthParamsResponseDto] to a [KdfParams] domain value. Returns null if
 * the server-sent KDF set deviates from the canonical [KdfParams] defaults (which
 * would mean an [AuthError.KdfMismatch] anyway — the data layer surfaces this
 * eagerly).
 */
internal fun AuthParamsResponseDto.toKdfParams(salt: ByteArray): KdfParams? {
    if (salt.size != KdfParams.SALT_BYTES) return null
    if (kdfFunction != KdfParams.ARGON2ID) return null
    if (kdfMemoryKb != KdfParams.MEMORY_KB) return null
    if (kdfIterations != KdfParams.ITERATIONS) return null
    if (kdfParallelism != KdfParams.PARALLELISM) return null
    if (outputBytes != KdfParams.OUTPUT_BYTES) return null
    return KdfParams(
        salt = salt,
        kdfFunction = kdfFunction,
        kdfMemoryKb = kdfMemoryKb,
        kdfIterations = kdfIterations,
        kdfParallelism = kdfParallelism,
        outputBytes = outputBytes,
    )
}