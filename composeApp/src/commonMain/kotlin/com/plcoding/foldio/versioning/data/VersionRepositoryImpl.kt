package com.plcoding.foldio.versioning.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.versioning.data.database.VersionDao
import com.plcoding.foldio.versioning.data.database.VersionEntity
import com.plcoding.foldio.versioning.data.dto.toDomain
import com.plcoding.foldio.versioning.data.dto.toEntity
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionError
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cache-first implementation of [VersionRepository].
 *
 * [observeVersions] follows the Wave-2 `Room.observe + revalidate-on-subscribe`
 * pattern: the DAO flow emits the cached rows on the first frame (REL-001 /
 * AC-005-008), and an `onStart` side-effect kicks off [refreshVersions] in
 * [applicationScope] so the network call doesn't tie the collector to a
 * specific ViewModel lifecycle. A subsequent network success upserts into
 * Room, which fans out to every active subscriber.
 *
 * Page 1 is the only page fetched on the implicit revalidate — the version
 * list endpoint defaults to `limit=50`, which covers the overwhelming
 * majority of files in one round trip. Paging beyond the first page (when
 * `hasMore = true`) is a presentation concern (AC-005-009 / PERF-004) and
 * not modelled here yet — the eventual paged consumer will call
 * [refreshVersions] with the page argument once the screen requests page 2.
 * For W5 scope, the first page is the working set.
 *
 * Mutating methods (restore / pin / unpin / delete / cleanup) call the API
 * first, then upsert Room on success — on failure the cache is untouched so
 * the optimistic UI flip in the ViewModel rolls back to the canonical Room
 * state (REL-004 / PERF-002). [restoreVersion] additionally signals
 * `FileRepository.refreshItem(fileId)` so the file row in the browser picks
 * up the new current-version metadata in-place without waiting for the
 * server's `ITEM_UPDATED` SSE round-trip (AC-005-016).
 *
 * Ktor + Room are main-safe per project memory `feedback_data_layer_patterns`
 * — no `withContext(io)` wrapping. [dispatchers] is injected anyway because
 * the [applicationScope] fire-and-forget launches inside [observeVersions]
 * use it as their [kotlinx.coroutines.CoroutineDispatcher], which is the
 * hook tests need to advance time deterministically via
 * `kotlinx.coroutines.test.advanceUntilIdle()` (the matching project pattern
 * across every other repository — `UploadRepositoryImpl`,
 * `FileRepositoryImpl`, `DownloadRepositoryImpl` — see ext-review
 * discussion r3324860543).
 */
internal class VersionRepositoryImpl(
    private val apiService: VersionsApiService,
    private val versionDao: VersionDao,
    private val fileRepository: FileRepository,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : VersionRepository {

    /**
     * Reference-counted set of fileIds with at least one active
     * [observeVersions] subscriber. Used by [onItemUpdated] to satisfy
     * ERR-008: an SSE `ITEM_UPDATED` only burns a network call when the
     * version-history screen for that fileId is open.
     *
     * Refcount (not just presence) handles configuration-change resubscribe
     * where the new collector starts before the old one cancels.
     */
    private val subscriberCounts: MutableMap<String, Int> = mutableMapOf()
    private val subscriberMutex = Mutex()

    /**
     * Per-fileId write serialisation (ext-review item N, discussion
     * r3324899608). Every Room write inside this repository acquires the
     * fileId-specific [Mutex] BEFORE mutating, so a concurrent
     * subscribe-time / SSE-triggered [refreshVersions] cannot land its
     * `versionDao.replaceFor(fileId, …)` on top of an in-flight user
     * mutation (pin / unpin / delete) and revert the user-visible state.
     *
     * The race the mutex closes (verbatim from the reviewer's note): a
     * mutation's PATCH/DELETE wins the server round, runs its targeted
     * `versionDao.upsert`, and THEN a background GET response from BEFORE
     * the mutation lands and wipes-and-rewrites the table with the
     * pre-mutation snapshot. Without the mutex the user sees their pin
     * visually revert seconds later.
     *
     * Per-fileId (not a global mutex) so mutations on file A never block
     * mutations / refreshes on file B. The map grows by one entry per
     * distinct file ever observed in a process lifetime — negligible for
     * the actual access pattern, and the map is reset on process death.
     * Same never-removed shape as [subscriberCounts] / `pinnedVersionIds`
     * in `ExternalEditCoordinator`: removing on completion would race a
     * concurrent acquire and silently mint a fresh `Mutex` between
     * release and remove.
     *
     * Network calls run OUTSIDE the mutex — only the Room write window
     * holds it. Holding the mutex across a multi-second HTTP call would
     * block mutations on the same file unnecessarily.
     */
    private val fileWriteMutexes: MutableMap<String, Mutex> = mutableMapOf()
    private val fileWriteMutexMapLock = Mutex()

    private suspend fun fileWriteMutex(fileId: String): Mutex =
        fileWriteMutexMapLock.withLock {
            fileWriteMutexes.getOrPut(fileId) { Mutex() }
        }

    override fun observeVersions(fileId: String): Flow<List<Version>> {
        // Hoisted outside onStart/onCompletion so the cleanup branch can
        // observe whether the increment actually ran. Without this guard, an
        // `onStart` cancellation BEFORE the `withLock { … }` block executes
        // would still fire `onCompletion` (which always runs on collection
        // end, including cancel), decrementing from 0 to -1 and clearing the
        // map entry even when a sibling subscriber had already incremented
        // for the same fileId. That clobber silently disables onItemUpdated
        // SSE refreshes for the still-open subscriber. See ext-review
        // discussion r3324760900.
        var didIncrement = false
        return versionDao.observeForFile(fileId)
            .map { entities -> entities.map(VersionEntity::toDomain) }
            .onStart {
                // Refcount the subscription so onItemUpdated can gate its
                // network call (ERR-008).
                subscriberMutex.withLock {
                    subscriberCounts[fileId] = (subscriberCounts[fileId] ?: 0) + 1
                    didIncrement = true
                }
                // Fire-and-forget revalidate on every subscribe: the cache is
                // emitted first (the DAO flow's natural behaviour), then this
                // background fetch updates Room which fans back out to the
                // same collector. Launched in applicationScope so a screen
                // teardown mid-fetch doesn't drop the cache update.
                // Dispatched on `dispatchers.io` so tests can step the
                // launch deterministically via `advanceUntilIdle()` rather
                // than relying on the application scope's production-only
                // SupervisorJob+io binding — same shape as every other
                // repository's fire-and-forget launches.
                applicationScope.launch(dispatchers.io) {
                    refreshVersions(fileId)
                }
            }
            .onCompletion {
                // NonCancellable so the cleanup mutex acquisition itself
                // cannot be cancelled — a cancellation arriving while the
                // decrement is suspended on `withLock` would otherwise leak
                // a stale counter entry. The `didIncrement` gate skips the
                // decrement entirely on the cancellation-before-increment
                // path. See ext-review discussion r3324760900.
                if (didIncrement) {
                    withContext(NonCancellable) {
                        subscriberMutex.withLock {
                            val next = (subscriberCounts[fileId] ?: 0) - 1
                            if (next <= 0) subscriberCounts.remove(fileId)
                            else subscriberCounts[fileId] = next
                        }
                    }
                }
            }
    }

    override suspend fun onItemUpdated(fileId: String) {
        val isObserved = subscriberMutex.withLock { subscriberCounts.containsKey(fileId) }
        if (!isObserved) return
        // Refresh failures are non-fatal — the next observe-resubscribe will
        // reconcile.
        refreshVersions(fileId)
    }

    override suspend fun getCachedVersions(fileId: String): List<Version> =
        versionDao.getForFile(fileId).map(VersionEntity::toDomain)

    override suspend fun refreshVersions(fileId: String): Result<Unit, DataError> {
        val result = apiService.listVersions(fileId = fileId, page = 0)
        return when (result) {
            is Result.Success -> {
                // Item K (ext-review r3324894957): mapping is INSIDE this try
                // because `FileVersionDto.toEntity` calls `Instant.parse` on
                // `createdAt`, which throws `IllegalArgumentException` on a
                // malformed ISO-8601 timestamp. Without the catch, a single
                // bad-timestamp row from the server escaped through
                // `applicationScope.launch` in `observeVersions`'s onStart
                // (no `CoroutineExceptionHandler`), and the VM never saw a
                // `Result.Failure` — leaving the UI stuck on its loading
                // skeleton. Map onto `DataError.Remote.SERIALIZATION` so the
                // failure flows through the same `Result<_, DataError>`
                // channel every other repository uses. CancellationException
                // is rethrown so structured concurrency keeps working.
                //
                // Item N (ext-review r3324899608): the entities computation
                // is inside the try but OUTSIDE fileWriteMutex — Instant.parse
                // is CPU-only and holds no Room state. The mutex wraps
                // ONLY the replaceFor write so a concurrent mutation
                // (pin/unpin/delete) doesn't get clobbered by this
                // wipe-and-rewrite of pre-mutation rows.
                try {
                    val entities = result.data.items.map { it.toEntity(fileId) }
                    fileWriteMutex(fileId).withLock {
                        // Atomic replace so the observe flow never sees an empty
                        // intermediate state during the refetch.
                        versionDao.replaceFor(fileId, entities)
                    }
                    Result.Success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    logger.warn(
                        TAG,
                        "refreshVersions: malformed timestamp in /versions response for $fileId",
                        e,
                    )
                    Result.Failure(DataError.Remote.SERIALIZATION)
                }
            }
            is Result.Failure -> Result.Failure(result.error)
        }
    }

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> =
        apiService.getDownloadUrl(fileId, versionId).map { it.toDomain() }

    override suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> {
        val result = apiService.restoreVersion(fileId, versionId)
        return when (result) {
            is Result.Success -> {
                logger.info(
                    TAG,
                    "Restore $fileId/$versionId → newVersionId=${result.data.newVersionId}",
                )
                // 1) Refetch the version list so the new top row is cached
                //    locally without waiting for the SSE round-trip
                //    (AC-005-015 / DUR-003).
                refreshVersions(fileId)
                // 2) Refresh the file row in the browser cache so its
                //    metadata (size / version number) updates in-place
                //    without flicker (AC-005-016, Track-1 contract).
                //    Failures here are non-fatal — the SSE `ITEM_UPDATED`
                //    event will reconcile.
                runCatching { fileRepository.refreshItem(fileId) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        logger.warn(
                            TAG,
                            "refreshItem after restore failed for $fileId",
                            it,
                        )
                    }
                Result.Success(Unit)
            }
            is Result.Failure -> Result.Failure(result.error)
        }
    }

    override suspend fun setPinned(
        fileId: String,
        versionId: String,
        pinned: Boolean,
    ): Result<Unit, DataError> {
        val result = apiService.setPinned(fileId, versionId, pinned)
        return when (result) {
            is Result.Success -> {
                // Take the server's canonical row — the response shape is the
                // updated FileVersionDto, so we don't have to patch the local
                // row by hand (PERF-002 / AC-005-018). Item K (ext-review
                // r3324894957): same `Instant.parse` boundary protection as
                // refreshVersions — a malformed `createdAt` here would
                // otherwise escape past the Result boundary.
                //
                // Item N (ext-review r3324899608): the entity computation
                // runs OUTSIDE fileWriteMutex (CPU-only); the mutex wraps
                // the upsert so a concurrent refreshVersions can't
                // replaceFor right after our targeted upsert and clobber
                // it with the pre-pin server snapshot.
                try {
                    val entity = result.data.toEntity(fileId)
                    fileWriteMutex(fileId).withLock {
                        versionDao.upsert(entity)
                    }
                    Result.Success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    logger.warn(
                        TAG,
                        "setPinned: malformed timestamp in /pin response for $fileId/$versionId",
                        e,
                    )
                    Result.Failure(DataError.Remote.SERIALIZATION)
                }
            }
            is Result.Failure -> Result.Failure(result.error)
        }
    }

    override suspend fun deleteVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> {
        // Client pre-flight per AC-005-023 / AC-005-024 / ERR-009: even with
        // the UI guard, the repository defends the contract — if the cached
        // row is the current or pinned version, fail locally without burning
        // a network call. ERR-009: current-version constraint takes
        // precedence when both flags are true.
        val cached = versionDao.getById(versionId)
        if (cached != null) {
            when {
                cached.isCurrent -> return Result.Failure(VersionError.VersionIsCurrent)
                cached.isPinned -> return Result.Failure(VersionError.VersionIsPinned)
            }
        }
        val result = apiService.deleteVersion(fileId, versionId)
        return when (result) {
            is Result.Success -> {
                // Item N (ext-review r3324899608): serialise the local
                // delete against a concurrent refreshVersions so the
                // replaceFor cannot re-insert the just-deleted row from
                // its pre-DELETE snapshot.
                fileWriteMutex(fileId).withLock {
                    versionDao.deleteByVersionId(versionId)
                }
                Result.Success(Unit)
            }
            is Result.Failure -> {
                // Defensive 409 remap per AC-005-025: the server-side error
                // for a current/pinned delete attempt should surface as the
                // feature-specific sealed variant rather than a generic
                // CONFLICT so the UI renders the precise message.
                if (result.error == DataError.Remote.CONFLICT && cached != null) {
                    when {
                        cached.isCurrent -> Result.Failure(VersionError.VersionIsCurrent)
                        cached.isPinned -> Result.Failure(VersionError.VersionIsPinned)
                        else -> Result.Failure(result.error)
                    }
                } else {
                    Result.Failure(result.error)
                }
            }
        }
    }

    override suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError> {
        val result = apiService.cleanupNonPinnedVersions(fileId)
        return when (result) {
            is Result.Success -> {
                // Server-side delete already applied — refresh the cache so
                // the UI reflects "current + pinned only" (AC-005-027).
                // Any refresh failure here is non-fatal; the next observe
                // tick or SSE event will reconcile.
                refreshVersions(fileId)
                Result.Success(result.data.deletedCount)
            }
            is Result.Failure -> Result.Failure(result.error)
        }
    }

    private companion object {
        const val TAG = "VersionRepo"
    }
}
