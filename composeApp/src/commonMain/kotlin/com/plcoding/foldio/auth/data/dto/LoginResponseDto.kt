package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body for `POST /auth/login`. Carries the token pair plus everything the
 * client needs to unwrap the master key:
 *
 *  - `salt` + `kdf*` — used to re-derive the wrapping key (`Argon2id(password, salt)`, then HKDF)
 *  - `wrappedMasterKey` — 60-byte AES-256-GCM blob; `unwrap(blob, wrappingKey)` yields
 *    the 32-byte master key
 *
 * The server omits `onboardingCompleted` in the new ZK envelope — onboarding is a
 * device-local flag (AC-001-059), so its absence here is by design.
 */
@Serializable
internal data class LoginResponseDto(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val wrappedMasterKey: String,
    val salt: String,
    val kdfFunction: String,
    val kdfMemoryKb: Int,
    val kdfIterations: Int,
    val kdfParallelism: Int,
)
