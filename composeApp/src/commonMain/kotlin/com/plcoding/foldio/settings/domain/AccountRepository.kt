package com.plcoding.foldio.settings.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result

/**
 * Reads the authenticated user's account profile for the Settings screen.
 *
 * Profile mutation is intentionally absent: password changes go through the
 * existing zero-knowledge `/auth/password-change` flow (auth feature), and
 * account deletion was discarded per the Settings gaps doc / ADR. This
 * repository is therefore read-only.
 */
interface AccountRepository {

    /** Fetches the account profile from `GET /account`. */
    suspend fun getAccount(): Result<Account, DataError>
}
