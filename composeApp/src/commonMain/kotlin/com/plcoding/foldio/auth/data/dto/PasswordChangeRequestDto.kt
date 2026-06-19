package com.plcoding.foldio.auth.data.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST /auth/password-change` (phase 1 of 2). Authenticated:
 * caller passes its current Bearer access token in the request header.
 *
 * `oldAuthKey` / `newAuthKey` are each `SHA-256` of the respective Argon2id output
 * (hashed client-side so the raw derivation never reaches server memory),
 * base64-encoded; the server applies a second `SHA-256`. Note the `wrappingKey`
 * used to produce `newWrappedMasterKey` is NOT hashed — it stays the raw Argon2id
 * output, or the wrapped key would be undecryptable.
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
