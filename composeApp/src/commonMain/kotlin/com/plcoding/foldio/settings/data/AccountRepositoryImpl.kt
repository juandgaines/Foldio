package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.settings.domain.Account
import com.plcoding.foldio.settings.domain.AccountRepository

internal class AccountRepositoryImpl(
    private val accountApiService: AccountApiService,
) : AccountRepository {

    override suspend fun getAccount(): Result<Account, DataError> =
        accountApiService.getAccount().map { it.toDomain() }
}
