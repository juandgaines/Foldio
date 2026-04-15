package com.plcoding.foldio.core.data.paging

import com.plcoding.foldio.core.domain.util.DataError

/**
 * Exception wrapper preserving the typed [DataError] across the Paging 3
 * boundary. Paging 3's `MediatorResult.Error` / `PagingSource.LoadResult.Error`
 * require a [Throwable], but stringifying the error in an `IllegalStateException`
 * loses the type information the UI needs to distinguish NoInternet from
 * Unauthorized from Server (flagged in PR #12 review).
 *
 * On the UI side, `LoadState.Error.error as? DataErrorException` recovers
 * the original [DataError].
 */
class DataErrorException(val dataError: DataError) : Exception(dataError.toString())
