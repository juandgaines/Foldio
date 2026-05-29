package com.plcoding.foldio.versioning.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Error

/**
 * Feature-local error taxonomy for the versioning surface, sitting next to
 * `FileManagementError` in the per-feature error model
 * (`feedback_error_layer_boundaries` in agent memory). Implements
 * [DataError] so the repository's `Result<_, DataError>` contract carries the
 * variants without bloating the core taxonomy with feature-specific cases.
 *
 * The 409 subtypes are split out of the generic [DataError.Remote.CONFLICT]
 * because the version-delete UI surfaces a different message per cause
 * (AC-005-023 vs AC-005-024) and the ViewModel pre-flight guards (AC-005-023,
 * AC-005-024) need to be able to map back from a defensive server 409 to the
 * right message even after the row's local state changed.
 */
sealed interface VersionError : DataError, Error {

    /**
     * `409 VERSION_IS_CURRENT` — attempted to delete the current version.
     * The UI should have blocked this before the call; mapped defensively
     * here per AC-005-025.
     */
    data object VersionIsCurrent : VersionError

    /**
     * `409 VERSION_IS_PINNED` — attempted to delete a pinned version.
     * Same pre-flight guard rationale as [VersionIsCurrent].
     */
    data object VersionIsPinned : VersionError
}
