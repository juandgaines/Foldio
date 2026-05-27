package com.plcoding.foldio.settings.data

import com.plcoding.foldio.settings.data.dto.AccountDto
import com.plcoding.foldio.settings.domain.Account
import kotlin.time.Instant

/**
 * Maps the [AccountDto] wire model to the [Account] domain model, parsing the
 * ISO-8601 `createdAt` string into a [kotlin.time.Instant] (matching how
 * `ItemMapper` parses item timestamps).
 */
internal fun AccountDto.toDomain(): Account = Account(
    email = email,
    createdAt = Instant.parse(createdAt),
)
