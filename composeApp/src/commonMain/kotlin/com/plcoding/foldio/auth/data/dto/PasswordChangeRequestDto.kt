package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/password-change` (phase 1 of 2). Authenticated:
 * caller passes its current Bearer access token in the request header.
 *
 * `newWrappedMasterKey` re-wraps the **same** master key under the new wrapping
 * key — encrypted content does not need to be re-encrypted, only the wrapper
 * changes.
 */
@Serializable
internal data class PasswordChangeRequestDto(
    val oldAuthKey: String,
    val newAuthKey: String,
    val newSalt: String,
    val newKdfFunction: String,
    val newKdfMemoryKb: Int,
    val newKdfIterations: Int,
    val newKdfParallelism: Int,
    val newWrappedMasterKey: String,
)
