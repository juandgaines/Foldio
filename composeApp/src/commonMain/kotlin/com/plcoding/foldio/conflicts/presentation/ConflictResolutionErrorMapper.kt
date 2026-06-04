package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.presentation.util.UiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_resolution_generic_error
import foldio.composeapp.generated.resources.conflict_resolution_not_found
import foldio.composeapp.generated.resources.conflict_stale_retry_snackbar
import foldio.composeapp.generated.resources.error_no_internet

/**
 * Maps a [DataError] from a conflict-resolution call to a user-facing
 * [UiText]. Dispatches at the call site per [[feedback_error_layer_boundaries]]:
 * a [ConflictResolutionError] (feature-local sealed subtype) gets its own
 * exhaustive `when`; any other [DataError] falls back to the core
 * [DataError.toUiText] mapping plus a conflict-specific fallback string.
 *
 * Kept presentation-side so the data layer never imports `UiText` /
 * `composeResources` (architecture rule).
 *
 * ADR-025 — the `KeepBothTokenInvalid` branch was removed alongside the
 * deleted `/resolve/keep-both` endpoint; the matching string resource is
 * also deleted because no code path can surface it anymore. The in-dialog
 * offline banner was also removed (Phase C.3) — offline errors now route
 * through the canonical [Res.string.error_no_internet] string used by every
 * other feature instead of the conflict-specific copy.
 */
internal fun DataError.toConflictResolutionUiText(): UiText = when (this) {
    is ConflictResolutionError -> toUiText()
    DataError.Remote.NO_INTERNET,
    DataError.Connection.NOT_CONNECTED,
    DataError.Connection.MESSAGE_SEND_FAILED -> UiText.Resource(Res.string.error_no_internet)
    // Fall back to the core mapping for any remaining transport / persistence
    // error; the core fallback string is generic ("Something went wrong") so
    // we re-route through a feature-specific generic copy when the core path
    // would land on `error_unknown`.
    else -> UiText.Resource(Res.string.conflict_resolution_generic_error)
}

/**
 * Exhaustive map for the W5' / ADR-025 feature-local error variants.
 */
private fun ConflictResolutionError.toUiText(): UiText = when (this) {
    ConflictResolutionError.FileNotFound ->
        UiText.Resource(Res.string.conflict_resolution_not_found)
    ConflictResolutionError.VersionMismatch ->
        UiText.Resource(Res.string.conflict_stale_retry_snackbar)
    ConflictResolutionError.Network ->
        UiText.Resource(Res.string.error_no_internet)
    ConflictResolutionError.LocalSourceMissing ->
        UiText.Resource(Res.string.conflict_resolution_not_found)
    is ConflictResolutionError.Unknown ->
        UiText.Resource(Res.string.conflict_resolution_generic_error)
}
