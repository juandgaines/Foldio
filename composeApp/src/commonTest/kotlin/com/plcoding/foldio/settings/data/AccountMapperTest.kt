package com.plcoding.foldio.settings.data

import com.plcoding.foldio.settings.data.dto.AccountDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class AccountMapperTest {

    @Test
    fun maps_email_and_parses_iso_instant() {
        val dto = AccountDto(
            email = "user@example.com",
            createdAt = "2026-04-12T08:00:00Z",
        )

        val account = dto.toDomain()

        assertEquals("user@example.com", account.email)
        assertEquals(Instant.parse("2026-04-12T08:00:00Z"), account.createdAt)
    }
}
