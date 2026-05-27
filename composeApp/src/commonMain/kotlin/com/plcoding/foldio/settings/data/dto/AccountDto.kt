package com.plcoding.foldio.settings.data.dto

import kotlinx.serialization.Serializable

/**
 * Wire model for `GET /account` (`docs/backend-api/02-account.md`).
 * `createdAt` is an ISO-8601 instant string, parsed to [kotlin.time.Instant]
 * in the mapper.
 */
@Serializable
internal data class AccountDto(
    val email: String,
    val createdAt: String,
)
