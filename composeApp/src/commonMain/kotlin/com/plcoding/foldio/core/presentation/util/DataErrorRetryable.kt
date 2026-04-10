package com.plcoding.foldio.core.presentation.util

import com.plcoding.foldio.core.domain.util.DataError

/**
 * Returns true when a [DataError] is caused by a transient condition (server 5xx,
 * timeout, network-level failure) where offering the user a "Retry" action makes
 * sense. Permanent failures (401, 403, 409, 400) return false because retrying
 * without user input would just produce the same error.
 *
 * Used by auth screens to decide whether to show a retry affordance on error
 * snackbars (AC-001-046 / REL-002).
 */
fun DataError.isRetryable(): Boolean = when (this) {
    DataError.Remote.SERVER_ERROR,
    DataError.Remote.SERVICE_UNAVAILABLE,
    DataError.Remote.REQUEST_TIMEOUT,
    DataError.Remote.NO_INTERNET,
    DataError.Remote.UNKNOWN -> true
    else -> false
}
