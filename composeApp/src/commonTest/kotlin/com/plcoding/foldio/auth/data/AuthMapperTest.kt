package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.data.mappers.toAuthInfo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Smoke test for [toAuthInfo] — the DTO → domain mapper. Trivial but pins the
 * contract that DTO fields map straight through to AuthInfo fields with no
 * accidental reordering.
 */
class AuthMapperTest {

    @Test
    fun `toAuthInfo maps all three fields straight through`() {
        val dto = TokenResponseDto(
            userId = "user-123",
            accessToken = "access-abc",
            refreshToken = "refresh-xyz",
        )

        val authInfo = dto.toAuthInfo()

        assertEquals("user-123", authInfo.userId)
        assertEquals("access-abc", authInfo.accessToken)
        assertEquals("refresh-xyz", authInfo.refreshToken)
    }
}
