package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey

/**
 * Shared no-op fakes for tests that compose `EditEnvelopeAligner` or
 * `DownloadRepositoryImpl` but don't exercise the warm-cache lifecycle.
 * Lives in `commonTest` so any module's tests can pull it in (no
 * platform dependencies).
 *
 * If a test ACTUALLY exercises the aligner / sweeper / write paths, use
 * a per-test in-memory fake instead (e.g. `FakeEditEnvelopeDao` in
 * `EditEnvelopeSweeperTest.kt`).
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

/** Single-line factory for tests that just need the aligner shape, never its behavior. */
internal fun noopEditEnvelopeAligner(logger: FoldioLogger): EditEnvelopeAligner =
    EditEnvelopeAligner(
        cacheStore = NoopEditEnvelopeCacheStore(),
        dao = NoopEditEnvelopeDao(),
        logger = logger,
    )
