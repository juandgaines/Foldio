package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.core.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In-memory fakes for the four Phase E / Gap E (ADR-026) save-back promotion
 * dependencies of [UploadRepositoryImpl]. Each records its mutations so a test
 * can assert exactly what was written / deleted and in which cache.
 *
 * Faithful enough for the promotion contract: the persistent store keys on
 * `(fileId, versionId)`, the `downloads` table upserts by `downloadId` (PK)
 * and scans by `fileId`, and the warm store/table mirror that shape.
 */
internal class FakeDownloadCacheStore : DownloadCacheStore {
    val bytesByKey = mutableMapOf<EnvelopeKey, ByteArray>()
    val writes = mutableListOf<EnvelopeKey>()
    val deletes = mutableListOf<EnvelopeKey>()
    var failOnWrite: Boolean = false

    /**
     * Invoked at the start of [write], before the bytes are recorded. Lets a
     * test observe surrounding state (e.g. whether the upload temp blob is
     * still present) at the exact moment of the cache write — used to prove
     * the promote-then-delete ordering invariant.
     */
    var onWrite: (suspend () -> Unit)? = null

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
        if (failOnWrite) throw RuntimeException("disk full (fake)")
        onWrite?.invoke()
        val key = EnvelopeKey(fileId, versionId)
        bytesByKey[key] = envelope
        writes += key
        return "file://download/$fileId/$versionId.bin"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        bytesByKey[EnvelopeKey(fileId, versionId)]

    override suspend fun size(fileId: String, versionId: String): Long? =
        bytesByKey[EnvelopeKey(fileId, versionId)]?.size?.toLong()

    override suspend fun delete(fileId: String, versionId: String) {
        val key = EnvelopeKey(fileId, versionId)
        bytesByKey.remove(key)
        deletes += key
    }

    private val partials = mutableMapOf<EnvelopeKey, ByteArray>()

    override suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray) {
        val key = EnvelopeKey(fileId, versionId)
        partials[key] = (partials[key] ?: ByteArray(0)) + bytes
    }

    override suspend fun partialSize(fileId: String, versionId: String): Long =
        partials[EnvelopeKey(fileId, versionId)]?.size?.toLong() ?: 0L

    override suspend fun promotePartial(fileId: String, versionId: String): String {
        val key = EnvelopeKey(fileId, versionId)
        partials.remove(key)?.let {
            bytesByKey[key] = it
            writes += key
        }
        return "file://download/$fileId/$versionId.bin"
    }

    override suspend fun deletePartial(fileId: String, versionId: String) {
        partials.remove(EnvelopeKey(fileId, versionId))
    }
}

internal class FakeEditEnvelopeCacheStore : EditEnvelopeCacheStore {
    val bytesByKey = mutableMapOf<EnvelopeKey, ByteArray>()
    val writes = mutableListOf<EnvelopeKey>()
    var failOnWrite: Boolean = false

    /** See [FakeDownloadCacheStore.onWrite] — observe state at write time. */
    var onWrite: (suspend () -> Unit)? = null

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
        if (failOnWrite) throw RuntimeException("disk full (fake)")
        onWrite?.invoke()
        val key = EnvelopeKey(fileId, versionId)
        bytesByKey[key] = envelope
        writes += key
        return "file://warm/$fileId/$versionId.bin"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        bytesByKey[EnvelopeKey(fileId, versionId)]

    override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean =
        bytesByKey.containsKey(EnvelopeKey(fileId, versionId))

    override suspend fun size(fileId: String, versionId: String): Long? =
        bytesByKey[EnvelopeKey(fileId, versionId)]?.size?.toLong()

    override suspend fun delete(fileId: String, versionId: String) {
        bytesByKey.remove(EnvelopeKey(fileId, versionId))
    }

    override suspend fun deleteByFileId(fileId: String) {
        bytesByKey.keys.filter { it.fileId == fileId }.forEach { bytesByKey.remove(it) }
    }

    override suspend fun deleteAll() {
        bytesByKey.clear()
    }

    override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = bytesByKey.keys.toSet()
}

internal class FakeDownloadDao : DownloadDao {
    // Keyed by downloadId (the table PK) so upsert REPLACE semantics match prod.
    val rows = mutableMapOf<String, DownloadEntity>()
    private val flow = MutableStateFlow<List<DownloadEntity>>(emptyList())

    /** Seed an existing pinned row (simulates a file marked Available offline). */
    fun seed(entity: DownloadEntity) {
        rows[entity.downloadId] = entity
        flow.value = rows.values.sortedBy { it.createdAt }
    }

    override suspend fun upsert(entity: DownloadEntity) {
        rows[entity.downloadId] = entity
        flow.value = rows.values.sortedBy { it.createdAt }
    }

    override fun observeAll(): Flow<List<DownloadEntity>> = flow

    override suspend fun byFileId(fileId: String): DownloadEntity? =
        rows.values.firstOrNull { it.fileId == fileId }

    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) {
        rows.values.firstOrNull { it.fileId == fileId }?.let {
            rows[it.downloadId] = it.copy(lastAccessedAt = timestamp)
        }
    }

    override suspend fun completedSizeBytes(): Long =
        rows.values.filter { it.state == DownloadState.COMPLETED.name }.sumOf { it.sizeBytes ?: 0L }

    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) {
        rows.values.firstOrNull { it.fileId == fileId }?.let {
            rows[it.downloadId] = it.copy(displayName = displayName)
        }
    }

    override suspend fun delete(fileId: String) {
        rows.values.filter { it.fileId == fileId }.forEach { rows.remove(it.downloadId) }
        flow.value = rows.values.sortedBy { it.createdAt }
    }
}

internal class FakeEditEnvelopeDao : EditEnvelopeDao {
    val rows = mutableMapOf<Pair<String, String>, EditEnvelopeEntity>()

    override suspend fun upsert(entity: EditEnvelopeEntity) {
        rows[entity.fileId to entity.versionId] = entity
    }

    override suspend fun byFileVersion(fileId: String, versionId: String): EditEnvelopeEntity? =
        rows[fileId to versionId]

    override suspend fun allOrderedByLastAccessedAsc(): List<EditEnvelopeEntity> =
        rows.values.sortedBy { it.lastAccessedAt }

    override suspend fun totalSize(): Long = rows.values.sumOf { it.byteSize }

    override suspend fun count(): Int = rows.size

    override suspend fun touchLastAccessed(fileId: String, versionId: String, now: Long) {
        rows[fileId to versionId]?.let { rows[fileId to versionId] = it.copy(lastAccessedAt = now) }
    }

    override suspend fun delete(fileId: String, versionId: String) {
        rows.remove(fileId to versionId)
    }

    override suspend fun deleteByFileId(fileId: String) {
        rows.keys.filter { it.first == fileId }.forEach { rows.remove(it) }
    }

    override suspend fun deleteOtherVersions(fileId: String, keepVersionId: String) {
        rows.keys.filter { it.first == fileId && it.second != keepVersionId }.forEach { rows.remove(it) }
    }

    override suspend fun versionsForFile(fileId: String): List<String> =
        rows.keys.filter { it.first == fileId }.map { it.second }

    override suspend fun deleteAll() {
        rows.clear()
    }
}
