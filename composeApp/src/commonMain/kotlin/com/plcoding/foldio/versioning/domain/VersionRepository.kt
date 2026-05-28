package com.plcoding.foldio.versioning.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for the per-file version surface.
 *
 * [FUTURE-PHASE] STUB — scaffold only. The full implementation is wired in
 * the Versioning feature pipeline run (`docs/plans/file-versioning.md`).
 * Every method body in the impl currently TODOs; consumers must not bind
 * to this interface until the pipeline completes.
 *
 * Maps 1:1 to the endpoint table in `docs/backend-api/06-versions.md`.
 */
interface VersionRepository {

    /**
     * Hot stream of versions for [fileId], newest first. Backed by a Room
     * cache in the eventual impl; revalidates on subscribe.
     */
    fun observeVersions(fileId: String): Flow<List<Version>>

    /** Pre-signed S3 URL for a single version's ciphertext envelope. */
    suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<String, DataError>

    /**
     * Restores [versionId] as the file's current version. Server emits an
     * `ITEM_UPDATED` SSE that Track 1's `refreshItem` path routes back to
     * the file row — see [FileRepository.refreshItem] for the contract.
     */
    suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError>

    /** Pins [versionId] so it survives bulk cleanup. */
    suspend fun pinVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError>

    /** Removes the pin flag from [versionId]. */
    suspend fun unpinVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError>

    /**
     * Bulk cleanup. Removes every non-current, non-pinned version for
     * [fileId]. Returns the count of removed versions for the success
     * snackbar.
     */
    suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError>
}
