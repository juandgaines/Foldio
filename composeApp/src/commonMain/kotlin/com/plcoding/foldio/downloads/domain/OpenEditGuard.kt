package com.plcoding.foldio.downloads.domain

/**
 * Guards proactive background refresh (Phase J / issue #199) from racing a file
 * the user currently has open in the external editor (ADR-026 §4 — the
 * open-time pin recorded in `ExternalEditCoordinator.pinnedVersionIds`).
 *
 * If a pinned file is mid-edit, a background refresh that swaps the persistent
 * cache to the server's newer version would advance the bytes underneath the
 * open editing session. The Slice 2 gate skips refresh when
 * [isOpenForEdit] returns `true` so the in-flight edit always closes against the
 * version it was opened from (its OCC `baseVersionId`).
 *
 * Platform actuals:
 *  - Android (`AndroidOpenEditGuard`) delegates to the process-heap pin map in
 *    `ExternalEditCoordinator` (SAF external-edit surface).
 *  - iOS (`NoOpOpenEditGuard`) always returns `false` — there is no SAF
 *    external-edit surface on iOS today.
 */
interface OpenEditGuard {

    /**
     * `true` when [fileId] is currently open for external edit and must NOT be
     * refreshed out from under the editing session; `false` otherwise.
     */
    fun isOpenForEdit(fileId: String): Boolean
}
