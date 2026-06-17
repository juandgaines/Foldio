package com.plcoding.foldio.versioning.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for the per-file version surface, mapping 1:1 to the
 * six endpoints in `docs/backend-api/06-versions.md`. The implementation is
 * cache-first per AC-005-008 / REL-001 — [observeVersions] emits the Room
 * cache immediately on subscribe and then triggers a network refresh, so the
 * list is never blank for a file whose history was previously fetched.
 *
 * Past-version preview reuses the existing decrypt-on-access path (R5.4 /
 * ADR-019). The repository hands out the presigned URL via [getDownloadUrl];
 * the master key never leaves the vault (AC-005-012, SEC-002) — there is no
 * crypto code in this feature.
 */
interface VersionRepository {

    /**
     * Hot stream of the cached version list for [fileId], sorted DESC by
     * `versionNumber` (the current version is always at position 0). Backed
     * by Room; on every subscribe the impl ALSO fires a background refresh
     * via [refreshVersions] so the cache stays current without the caller
     * having to coordinate refetches.
     *
     * Never blank for a file whose history was previously loaded — Room emits
     * the last-known list on the first frame (REL-001, AC-005-008).
     */
    fun observeVersions(fileId: String): Flow<List<Version>>

    /**
     * One-shot lookup of the locally cached versions. Used by the preview
     * gate and by callers that need to make a synchronous decision (e.g.
     * pre-flight delete) without subscribing to a flow.
     */
    suspend fun getCachedVersions(fileId: String): List<Version>

    /**
     * Forces a network refetch of [fileId]'s version list. The implementation
     * upserts the result into Room, which fans out to every active
     * [observeVersions] subscriber. Called from [observeVersions]'s
     * revalidate-on-subscribe path and from the SSE event dispatcher when an
     * `ITEM_UPDATED` event arrives for a file whose history is open.
     */
    suspend fun refreshVersions(fileId: String): Result<Unit, DataError>

    /**
     * SSE entry point: signals that the server's canonical view of [fileId]
     * has changed (typically an `ITEM_UPDATED` event after a remote restore /
     * pin / unpin / cleanup). The impl refreshes the version list ONLY when
     * the version-history screen for [fileId] is currently subscribed via
     * [observeVersions] — otherwise it returns silently so a background
     * cross-device sync doesn't burn a network call for a screen the user
     * isn't looking at (AC-005-017 / AC-005-020 / REL-002 / ERR-008).
     */
    suspend fun onItemUpdated(fileId: String)

    /**
     * Presigned S3 URL + expiry for [versionId]'s ciphertext envelope.
     * 15-minute TTL — callers must re-request if the URL expires mid-fetch
     * (AC-005-013).
     */
    suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError>

    /**
     * Restores [versionId] as the file's current version. Copy-on-restore —
     * the server creates a NEW version row at the top of the list
     * (AC-005-014, DUR-003), no intermediate versions are removed.
     *
     * On success the impl re-fetches the version list AND signals
     * `FileRowRefresher.refreshItem(fileId)` via the SSE event dispatcher path
     * so the file row in the browser updates its metadata in-place
     * (AC-005-016).
     */
    suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError>

    /**
     * Toggles the pin flag on [versionId] via
     * `PATCH /content-items/{fileId}/versions/{versionId}` with body
     * `{"isPinned": <pinned>}`. The boolean drives the body — a single method
     * rather than two avoids surface duplication; the call site reads more
     * naturally as `setPinned(..., pinned = true)`.
     *
     * On `200 OK` the impl optimistically upserts the Room row so the pin
     * indicator toggles immediately without a full list refresh (AC-005-018 /
     * PERF-002). On failure the optimistic flip is rolled back (REL-004).
     */
    suspend fun setPinned(
        fileId: String,
        versionId: String,
        pinned: Boolean,
    ): Result<Unit, DataError>

    /**
     * Deletes a single non-current, non-pinned version. The implementation
     * pre-flights the local cached row to enforce AC-005-023 / AC-005-024
     * (current/pinned versions cannot be deleted) and returns
     * [VersionError.VersionIsCurrent] / [VersionError.VersionIsPinned] WITHOUT
     * calling the network. Defensive 409s from the server are mapped to the
     * same sealed variants per AC-005-025.
     */
    suspend fun deleteVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError>

    /**
     * Bulk cleanup. Removes every non-current, non-pinned version for
     * [fileId] server-side; on `200 OK` the impl refreshes the local list
     * and returns `BulkCleanupDto.deletedCount` for the success snackbar
     * (AC-005-028).
     */
    suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError>
}
