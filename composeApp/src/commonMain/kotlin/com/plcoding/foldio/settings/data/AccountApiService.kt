package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.settings.data.dto.AccountDto
import io.ktor.client.HttpClient

/**
 * Ktor service for the account endpoint (`docs/backend-api/02-account.md`).
 * Read-only — the legacy `PATCH /account` is intentionally not exposed; password
 * changes go through the zero-knowledge `/auth/password-change` flow.
 */
internal class AccountApiService(
    private val httpClient: HttpClient,
) {

    suspend fun getAccount(): Result<AccountDto, DataError.Remote> =
        httpClient.get<AccountDto>(route = "/account")
}
