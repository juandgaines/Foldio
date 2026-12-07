package com.plcoding.foldio.externaledit.data

import androidx.paging.PagingData
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.crypto.AndroidLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.core.database.EditEnvelopeEntity
import com.plcoding.foldio.core.database.ExternalEditKeyDao
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.core.domain.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

/** Single-thread-friendly dispatcher provider for the instrumented tests. */
internal class TestDispatchers : DispatcherProvider {
    override val main = Dispatchers.Unconfined
    override val io = Dispatchers.Unconfined
    override val default = Dispatchers.Unconfined
}

internal fun stubItem(
    id: String = "doc-1",
    name: String = "notes.txt",
    mimeType: String? = "text/plain",
    sizeBytes: Long? = 42L,
    currentVersionId: String? = "v-1",
    parentId: String? = null,
): Item = Item(
    id = id,
    name = name,
    type = FileType.REGULAR,
    parentId = parentId,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    currentVersionId = currentVersionId,
    createdAt = Instant.fromEpochSeconds(1_700_000_000L),
    updatedAt = Instant.fromEpochSeconds(1_700_000_000L),
)

/**
 * Records whether [loadPlaintext] was invoked so a test can assert metadata
 * queries never decrypt. Returns a fixed plaintext when reached.
 */
internal class RecordingFileContentResolver(
    private val plaintext: ByteArray = "hello".encodeToByteArray(),
) : FileContentResolver {
    var loadCount = 0
        private set

    /** The `versionId` passed to the most recent [loadPlaintext] call —
     *  used by the #178 regression test to assert the network fallback
     *  targeted the server-confirmed `currentVersionId`, not a stale one. */
    var lastVersionId: String? = null
        private set

    override suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError> {
        loadCount++
        lastVersionId = versionId
        return Result.Success(plaintext)
    }

    override suspend fun loadEnvelopeAndPlaintext(
        fileId: String,
        versionId: String,
    ): Result<com.plcoding.foldio.downloads.domain.EnvelopeAndPlaintext, DataError> {
        loadCount++
        lastVersionId = versionId
        return Result.Success(
            com.plcoding.foldio.downloads.domain.EnvelopeAndPlaintext(
                ciphertext = ByteArray(0),
                wrappedDek = "",
                plaintext = plaintext,
            ),
        )
    }
}

/**
 * In-memory [DownloadDao] for the External-Edit tests. Mirrors the production
 * DAO contract for `byFileId` (the External-Edit cache-hit decrypt path's only
 * reader). Use [seedRow] to stage a row with the per-version `wrappedDek` the
 * cache-hit path needs.
 */
internal class FakeDownloadDao : DownloadDao {
    private val rows = MutableStateFlow<List<DownloadEntity>>(emptyList())

    fun seedRow(
        fileId: String,
        versionId: String,
        wrappedDek: String,
    ) {
        rows.value = rows.value.filterNot { it.fileId == fileId } + DownloadEntity(
            downloadId = "fake-$fileId",
            fileId = fileId,
            versionId = versionId,
            displayName = "fake.bin",
            state = DownloadState.COMPLETED.name,
            bytesDownloaded = 0L,
            totalBytes = null,
            localCiphertextPath = "file://fake/$fileId-$versionId",
            sizeBytes = null,
            createdAt = 0L,
            lastAccessedAt = null,
            errorReason = null,
            wrappedDek = wrappedDek,
        )
    }

    override suspend fun upsert(entity: DownloadEntity) {
        rows.value = rows.value.filterNot { it.downloadId == entity.downloadId } + entity
    }

    override fun observeAll(): kotlinx.coroutines.flow.Flow<List<DownloadEntity>> = rows

    override suspend fun byFileId(fileId: String): DownloadEntity? =
        rows.value.firstOrNull { it.fileId == fileId }

    override suspend fun completedSizeBytes(): Long =
        rows.value.filter { it.state == DownloadState.COMPLETED.name }.sumOf { it.sizeBytes ?: 0L }

    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) = Unit

    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) = Unit

    override suspend fun delete(fileId: String) {
        rows.value = rows.value.filterNot { it.fileId == fileId }
    }
}

/**
 * In-memory [DownloadCacheStore]. Seed via [seed] to simulate a download-gated
 * cache hit; an absent key is a miss. Records read calls so a test can assert
 * cache-first behaviour.
 */
internal class FakeDownloadCacheStore(
    private val seeded: MutableMap<String, ByteArray> = mutableMapOf(),
) : DownloadCacheStore {
    var readCount = 0
        private set

    private fun key(fileId: String, versionId: String) = "$fileId|$versionId"

    fun seed(fileId: String, versionId: String, envelope: ByteArray) {
        seeded[key(fileId, versionId)] = envelope
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? {
        readCount++
        return seeded[key(fileId, versionId)]
    }

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
        seeded[key(fileId, versionId)] = envelope
        return "file://fake/${key(fileId, versionId)}"
    }

    override suspend fun size(fileId: String, versionId: String): Long? =
        seeded[key(fileId, versionId)]?.size?.toLong()

    override suspend fun delete(fileId: String, versionId: String) {
        seeded.remove(key(fileId, versionId))
    }

    private val partials = mutableMapOf<String, ByteArray>()

    override suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray) {
        val k = key(fileId, versionId)
        partials[k] = (partials[k] ?: ByteArray(0)) + bytes
    }

    override suspend fun partialSize(fileId: String, versionId: String): Long =
        partials[key(fileId, versionId)]?.size?.toLong() ?: 0L

    override suspend fun promotePartial(fileId: String, versionId: String): String {
        val k = key(fileId, versionId)
        partials.remove(k)?.let { seeded[k] = it }
        return "file://fake/$k"
    }

    override suspend fun deletePartial(fileId: String, versionId: String) {
        partials.remove(key(fileId, versionId))
    }
}

/**
 * [FileDecryptor] returning a fixed plaintext for any cached envelope; records
 * invocations so a test can assert the local-decrypt path was taken on a cache
 * hit (vs the network resolver).
 */
internal class RecordingFileDecryptor(
    private val plaintext: ByteArray = "decrypted-from-cache".encodeToByteArray(),
) : FileDecryptor {
    var decryptCount = 0
        private set
    /** The `wrappedDek` passed to the most recent [decrypt] call. Lets the #188
     *  cache-hit test assert the row's `wrappedDek` is what gets unwrapped. */
    var lastWrappedDek: String? = null
        private set
    var lastVersionId: String? = null
        private set

    /** When non-null, the next [decrypt] call throws this — used by the #188
     *  within-user DEK substitution test (chunk AEAD fails under a swapped wrap). */
    var nextThrow: com.plcoding.foldio.core.domain.crypto.DecryptionException? = null

    override suspend fun decrypt(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        ciphertext: ByteArray,
    ): ByteArray {
        decryptCount++
        lastWrappedDek = wrappedDek
        lastVersionId = versionId
        nextThrow?.let {
            nextThrow = null
            throw it
        }
        return plaintext
    }

    // Keyed overload (ADR-011 Worker path) — same fixed plaintext; the supplied
    // key is irrelevant to this fake's behaviour.
    override suspend fun decrypt(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        ciphertext: ByteArray,
        masterKey: com.plcoding.foldio.core.domain.crypto.MasterKey,
    ): ByteArray = decrypt(fileId, versionId, wrappedDek, ciphertext)

    /**
     * Streaming overload (#298) — drains the cipher source by calling [readFully]
     * once over the whole envelope (so the cache-file / network source is still
     * consumed), then emits the fixed plaintext to [write] in one chunk.
     * `nextThrow` semantics match [decrypt].
     */
    override suspend fun decryptStream(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        masterKey: com.plcoding.foldio.core.domain.crypto.MasterKey,
        cipherSize: Long,
        readFully: suspend (buf: ByteArray, len: Int) -> Unit,
        write: suspend (buf: ByteArray, len: Int) -> Unit,
    ) {
        decryptCount++
        lastWrappedDek = wrappedDek
        lastVersionId = versionId
        nextThrow?.let {
            nextThrow = null
            throw it
        }
        if (cipherSize > 0) {
            readFully(ByteArray(cipherSize.toInt()), cipherSize.toInt())
        }
        write(plaintext, plaintext.size)
    }

    // Raw-DEK overload (ADR-038) — same fixed-plaintext behaviour as the keyed one.
    override suspend fun decryptStream(
        fileId: String,
        versionId: String,
        dek: ByteArray,
        cipherSize: Long,
        readFully: suspend (buf: ByteArray, len: Int) -> Unit,
        write: suspend (buf: ByteArray, len: Int) -> Unit,
    ) {
        decryptCount++
        lastVersionId = versionId
        nextThrow?.let {
            nextThrow = null
            throw it
        }
        if (cipherSize > 0) {
            readFully(ByteArray(cipherSize.toInt()), cipherSize.toInt())
        }
        write(plaintext, plaintext.size)
    }
}

/**
 * Records every Edit-save-back enqueue so a test can assert the coordinator
 * routes through the scheduler (Fix-7) instead of calling
 * `UploadRepository.upload(...)` synchronously. Mirrors the
 * `RecordingUploadRepository` contract on the fields the OCC tests assert.
 */
internal class RecordingBackgroundUploadScheduler : BackgroundUploadScheduler {
    var enqueueExternalEditCount = 0
        private set
    var lastExternalEditFileId: String? = null
        private set
    var lastExternalEditBaseVersionId: String? = null
        private set
    var lastExternalEditTempFilePath: String? = null
        private set

    val enqueueUploadCalls = mutableListOf<String>()

    override suspend fun enqueueUpload(uploadId: String) {
        enqueueUploadCalls += uploadId
    }

    override suspend fun cancelUpload(uploadId: String) = Unit
    override suspend fun cancelAllUploads() = Unit

    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) {
        enqueueExternalEditCount++
        lastExternalEditFileId = existingFileId
        lastExternalEditTempFilePath = tempFilePath
        lastExternalEditBaseVersionId = baseVersionId
    }

    override suspend fun rescheduleActiveWork() = Unit
}

/** Records every upload() so the read-only / no-version path can be asserted. */
internal class RecordingUploadRepository : UploadRepository {
    var uploadCount = 0
        private set

    /** The `baseVersionId` the most recent upload() was called with — used by
     *  the OCC test to assert the version pinned at edit-open time (not the
     *  one that the cache may have advanced to mid-edit) is what gets sent. */
    var lastBaseVersionId: String? = null
        private set

    /** The `existingFileId` of the most recent upload() — must equal the item id on the new-version path. */
    var lastExistingFileId: String? = null
        private set

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): Result<String, UploadError> {
        uploadCount++
        lastBaseVersionId = baseVersionId
        lastExistingFileId = existingFileId
        return Result.Success("upload-1")
    }

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> = Result.Success(emptyList())

    override suspend fun resume(uploadId: String) =
        Result.Failure(UploadError.SourceUnreadable())

    override suspend fun resumeUpload(uploadId: String, masterKey: MasterKey) =
        Result.Failure(UploadError.SourceUnreadable())

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> {
        // Mirrors the upload(...) recorder so the same OCC assertions work
        // when a future test drives the Worker entry point directly.
        uploadCount++
        lastBaseVersionId = baseVersionId
        lastExistingFileId = existingFileId
        return Result.Success("upload-external-edit-1")
    }

    override suspend fun reinitiate(uploadId: String) =
        Result.Failure(UploadError.SourceUnreadable())

    override suspend fun clearErrorCode(uploadId: String) = Unit
    override suspend fun cancel(uploadId: String) = Result.Success(Unit)
    override suspend fun listActiveUploads() =
        Result.Success(emptyList<com.plcoding.foldio.upload.domain.ActiveUpload>())
    override suspend fun cancelRemote(uploadId: String) = Result.Success(Unit)
    override suspend fun cancelAllUploads() = Unit
    override fun observeProgress(correlationId: String): Flow<UploadProgress> = emptyFlow()
}

/** Cache-only fake — only [getCachedItem] + [refreshItem] are exercised by
 *  External-Edit. Backing map is exposed mutable so OCC tests can simulate an
 *  SSE-driven cache update happening between [decryptToTemp] and
 *  [captureNewVersion].
 *
 *  [refreshItem] mirrors the cache by default (Item is server-confirmed equal
 *  to what `getCachedItem` returns). Tests that need to simulate a
 *  restore-mid-flight race override [refreshItemOverride] to return a different
 *  Item from the cache snapshot — that's the seam the #178 regression test
 *  uses to prove `decryptToTemp` opens against the server-confirmed version,
 *  not whatever Room happens to hold. [refreshItemError] forces a failure
 *  Result (e.g. NOT_FOUND on a deleted item, or a network blip). */
internal class FakeFileRepository(
    val cached: MutableMap<String, Item>,
) : FileRepository {

    /** When non-null, [refreshItem] returns this Item AND upserts it into the
     *  cache (mirroring `FileRepositoryImpl.refreshItem`'s `itemDao.upsert`).
     *  Use this to simulate a restore having landed on the server and being
     *  observed at edit-open time. */
    var refreshItemOverride: Item? = null

    /** When non-null, [refreshItem] returns Failure with this error.
     *  Takes precedence over [refreshItemOverride] when both are set. */
    var refreshItemError: DataError? = null

    var refreshItemCallCount: Int = 0
        private set

    override suspend fun getCachedItem(id: String): Item? = cached[id]

    // --- everything else unused by External-Edit ---
    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = emptyFlow()

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> = emptyFlow()
    override fun pagedRecents(): Flow<PagingData<Item>> = emptyFlow()
    override suspend fun getItems(parentId: String?, cursor: String?, limit: Int) =
        Result.Success(PaginatedItems(emptyList(), null, false))
    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> = emptyFlow()
    override suspend fun getItem(id: String) = Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun getRecents(limit: Int) = Result.Success(emptyList<Item>())
    override suspend fun getStorageUsage() = Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun createFolder(name: String, parentId: String?) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun renameItem(id: String, name: String, baseVersionId: String?) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun deleteItem(id: String): EmptyResult<DataError> =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun batchDeleteAsync(itemIds: List<String>) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun batchMoveAsync(itemIds: List<String>, targetParentId: String?) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun pollBatchDeleteStatus(operationId: String) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun pollBatchMoveStatus(operationId: String) =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<com.plcoding.foldio.filemanagement.domain.FolderCopyStatus, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)
    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> {
        refreshItemCallCount++
        refreshItemError?.let { return Result.Failure(it) }
        val item = refreshItemOverride ?: cached[itemId]
            ?: return Result.Failure(DataError.Remote.NOT_FOUND)
        // Mirror FileRepositoryImpl.refreshItem: upsert on success so the
        // next getCachedItem reads the freshly-fetched row.
        cached[itemId] = item
        return Result.Success(item)
    }
    override suspend fun invalidateAll() = Unit
}

/**
 * Cache-only [com.plcoding.foldio.versioning.domain.VersionRepository] fake for
 * the W5' preview pivot (#165 / #172). Only [getCachedVersions] is exercised
 * by the External-Edit coordinator (used by `cachedVersion(...)` to look up
 * a past version's plaintext size for the SAF queryDocument cursor). Every
 * other repository surface area is unused here.
 */
internal class FakeVersionRepository(
    val versionsByFile: MutableMap<String, List<com.plcoding.foldio.versioning.domain.Version>> = mutableMapOf(),
) : com.plcoding.foldio.versioning.domain.VersionRepository {

    override fun observeVersions(fileId: String): kotlinx.coroutines.flow.Flow<List<com.plcoding.foldio.versioning.domain.Version>> =
        kotlinx.coroutines.flow.emptyFlow()

    override suspend fun getCachedVersions(fileId: String): List<com.plcoding.foldio.versioning.domain.Version> =
        versionsByFile[fileId].orEmpty()

    override suspend fun refreshVersions(fileId: String): Result<Unit, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)

    override suspend fun onItemUpdated(fileId: String) = Unit

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<com.plcoding.foldio.core.domain.download.DownloadUrlInfo, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)

    override suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)

    override suspend fun setPinned(
        fileId: String,
        versionId: String,
        pinned: Boolean,
    ): Result<Unit, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)

    override suspend fun deleteVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)

    override suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError> =
        Result.Failure(DataError.Local.UNKNOWN)
}

/** Stub [com.plcoding.foldio.versioning.domain.Version] for past-version tests. */
internal fun stubVersion(
    id: String = "v-1",
    fileId: String = "doc-1",
    versionNumber: Int = 1,
    plaintextSize: Long = 42L,
    wrappedDek: String = "wrap-$id",
    isCurrent: Boolean = false,
): com.plcoding.foldio.versioning.domain.Version =
    com.plcoding.foldio.versioning.domain.Version(
        id = id,
        fileId = fileId,
        versionNumber = versionNumber,
        sizeBytes = plaintextSize + 32, // envelope size > plaintext (AEAD overhead)
        plaintextSize = plaintextSize,
        chunkSize = 1024 * 1024,
        chunkCount = 1,
        createdAt = Instant.fromEpochSeconds(1_700_000_000L),
        deviceName = "Test Device",
        isPinned = false,
        isCurrent = isCurrent,
        wrappedDek = wrappedDek,
    )

// region ADR-026 warm-cache noop fakes ------------------------------------

/**
 * Mirrors `commonTest`'s [com.plcoding.foldio.externaledit.data.NoopEditEnvelopeCacheStore]
 * in [WarmCacheTestFakes.kt]. Duplicated here because the `androidDeviceTest`
 * source set deliberately does NOT inherit from `commonTest`
 * (`sourceSetTreeName` unset per `docs/testing/instrumented-tests.md`), so
 * `internal` symbols from commonTest aren't visible. Small intentional
 * duplication — the canonical noop trio shape MUST match.
 *
 * Used by tests composing [ExternalEditCoordinator] or
 * [DownloadRepositoryImpl] that don't exercise the warm-cache lifecycle.
 */
internal class NoopEditEnvelopeCacheStore : EditEnvelopeCacheStore {
    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String = ""
    override suspend fun read(fileId: String, versionId: String): ByteArray? = null
    override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean = false
    override suspend fun size(fileId: String, versionId: String): Long? = null
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun deleteByFileId(fileId: String) = Unit
    override suspend fun deleteAll() = Unit
    override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = emptySet()
}

internal class NoopEditEnvelopeDao : EditEnvelopeDao {
    override suspend fun upsert(entity: EditEnvelopeEntity) = Unit
    override suspend fun byFileVersion(fileId: String, versionId: String): EditEnvelopeEntity? = null
    override suspend fun allOrderedByLastAccessedAsc(): List<EditEnvelopeEntity> = emptyList()
    override suspend fun totalSize(): Long = 0L
    override suspend fun count(): Int = 0
    override suspend fun touchLastAccessed(fileId: String, versionId: String, now: Long) = Unit
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun deleteByFileId(fileId: String) = Unit
    override suspend fun deleteOtherVersions(fileId: String, keepVersionId: String) = Unit
    override suspend fun versionsForFile(fileId: String): List<String> = emptyList()
    override suspend fun deleteAll() = Unit
}

/**
 * Always-connected [NetworkObserver] for tests that don't exercise the
 * connectivity gate. ADR-026 Phase I added a `networkObserver` dep to
 * [ExternalEditCoordinator] so the lazy-refresh path can short-circuit
 * when offline; the pre-Phase-I tests don't drive that gate and want the
 * "online" baseline.
 */
internal class FakeNetworkObserver(
    isConnected: Boolean = true,
    isOnWifi: Boolean = true,
) : NetworkObserver {
    private val _connected = MutableStateFlow(isConnected)
    private val _wifi = MutableStateFlow(isOnWifi)
    override val isConnected: StateFlow<Boolean> get() = _connected
    override val isOnWifi: StateFlow<Boolean> get() = _wifi
}

/**
 * No-op [DownloadRepository] for tests that compose [ExternalEditCoordinator]
 * but never exercise the download / lazy-refresh leg. Every method returns
 * a success with no side effects; `observeDownloads()` emits an empty list
 * once and stays open.
 */
internal class NoopDownloadRepository : DownloadRepository {
    override fun observeDownloads(): Flow<List<DownloadStatus>> = flowOf(emptyList())
    override fun observeRefreshingFileIds(): Flow<Set<String>> = flowOf(emptySet())
    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun cancelDownload(fileId: String) = Unit
    override suspend fun evictDownload(fileId: String) = Unit
}

/**
 * Single-line factory for tests that need an [EditEnvelopeSweeper] instance
 * but never exercise its behaviour. Composes the noop dao + store from this
 * file with a unconfined [DispatcherProvider] and a child [CoroutineScope]
 * of the caller's choice. The caller owns scope lifecycle (cancel it in
 * `@After`) so the sweeper's `init`-launched cold-start sweep doesn't
 * outlive the test.
 */
internal fun noopEditEnvelopeSweeper(
    applicationScope: CoroutineScope,
    dispatchers: DispatcherProvider = TestDispatchers(),
    logger: FoldioLogger,
): EditEnvelopeSweeper = EditEnvelopeSweeper(
    dao = NoopEditEnvelopeDao(),
    store = NoopEditEnvelopeCacheStore(),
    applicationScope = applicationScope,
    dispatchers = dispatchers,
    logger = logger,
)

// endregion

/** In-memory [ExternalEditKeyDao] (ADR-038 save-back keys). */
internal class InMemoryExternalEditKeyDao : ExternalEditKeyDao {
    val rows = java.util.concurrent.ConcurrentHashMap<String, ExternalEditKeyEntity>()
    override suspend fun upsert(entity: ExternalEditKeyEntity) { rows[entity.docId] = entity }
    override suspend fun get(docId: String): ExternalEditKeyEntity? = rows[docId]
    override suspend fun delete(docId: String) { rows.remove(docId) }
    override suspend fun clearAll() = rows.clear()
}

/** A real [ExternalEditKeyStore] over the AndroidKeyStore sealer; [vault] must be unlocked to prepare keys. */
internal fun testEditKeyStore(
    logger: FoldioLogger,
    vault: MasterKeyVault = InMemoryMasterKeyVault(),
    dao: ExternalEditKeyDao = InMemoryExternalEditKeyDao(),
    sealer: LocalDekSealer = AndroidLocalDekSealer(TestDispatchers()),
): ExternalEditKeyStore = ExternalEditKeyStore(
    dao = dao,
    preparer = BackgroundDekPreparer(vault, sealer, defaultChunkCipher()),
    sealer = sealer,
    logger = logger,
)
