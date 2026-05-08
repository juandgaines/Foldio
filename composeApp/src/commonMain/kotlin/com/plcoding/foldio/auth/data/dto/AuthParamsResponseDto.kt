package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body for `POST /auth/params`. `salt` and the `kdf*` fields feed directly
 * into the client's Argon2id derivation. The repository converts these into a
 * `KdfParams` domain value for the [com.plcoding.foldio.core.domain.crypto.PasswordKdf]
 * call.
 */
@Serializable
internal data class AuthParamsResponseDto(
    val salt: String,
    val kdfFunction: String,
    val kdfMemoryKb: Int,
    val kdfIterations: Int,
    val kdfParallelism: Int,
    val outputBytes: Int,
)
