package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import kotlin.time.Instant

/**
 * Shared fakes for the Downloads data-layer integration test. The seams that
 * the integration test replaces are the two *outbound* dependencies — the
 * network ([DownloadApiService]) — while everything else (the repository, the
 * Room DAO, the on-disk cache store) is the REAL production code. This is the
 * "fake at the network seam, real everything else" shape the team-lead asked
 * for: no HTTP, no S3, but a genuine Room write + a genuine file on disk.
 */

/** Instant dispatchers — the integration test drives everything on the test thread. */
internal class TestDispatchers : DispatcherProvider {
    override val main get() = Dispatchers.Unconfined
    override val io get() = Dispatchers.Unconfined
    override val default get() = Dispatchers.Unconfined
}

/**
 * Fake [DownloadApiService] standing in for the network. `getDownloadUrl`
 * returns a canned presigned URL; `fetchCiphertext` returns the seeded envelope
 * bytes (or a configurable failure) without touching Ktor.
 *
 * [DownloadApiService] is an `open class` (not an interface), so we subclass it
 * with a throwaway [HttpClient] that is never actually used — every network
 * method is overridden.
 */
internal class FakeDownloadApiService(
    private val envelope: ByteArray? = "ciphertext-envelope-bytes".encodeToByteArray(),
    private val urlResult: Result<DownloadUrlInfo, DataError>? = null,
    private val fetchFailure: DataError? = null,
) : DownloadApiService(HttpClient()) {

    var getUrlCount = 0
        private set
    var fetchCount = 0
        private set

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> {
        getUrlCount++
        return urlResult ?: Result.Success(
            DownloadUrlInfo(
                url = "https://s3.test/$fileId/$versionId",
                expiresAt = Instant.fromEpochMilliseconds(0),
                wrappedDek = "QUJDRA==",
                chunkSize = 64 * 1024,
                chunkCount = 1,
            ),
        )
    }

    override suspend fun fetchCiphertext(url: String): Result<ByteArray, DataError> {
        fetchCount++
        fetchFailure?.let { return Result.Failure(it) }
        return Result.Success(envelope ?: ByteArray(0))
    }

    override fun fetchCiphertextRangeStreaming(
        url: String,
        startByte: Long,
    ): Flow<RangeEvent> {
        val env = envelope ?: ByteArray(0)
        val start = startByte.toInt().coerceIn(0, env.size)
        val slice = env.copyOfRange(start, env.size)
        return flow {
            fetchCount++
            // HTTP errors surface as a thrown DataErrorException (mirrors prod).
            fetchFailure?.let { throw DataErrorException(it) }
            emit(
                RangeEvent.Header(
                    isFullRestart = false,
                    totalLength = env.size.toLong(),
                    alreadyComplete = slice.isEmpty(),
                ),
            )
            if (slice.isNotEmpty()) emit(RangeEvent.Chunk(slice))
        }
    }
}

/** No-op scheduler — the integration test drives resumeDownload directly. */
internal class FakeBackgroundDownloadScheduler : BackgroundDownloadScheduler {
    override suspend fun enqueueDownload(fileId: String, versionId: String) = Unit
    override suspend fun cancelDownload(fileId: String, versionId: String) = Unit
    override suspend fun cancelAllDownloads() = Unit
    override suspend fun rescheduleActiveWork() = Unit
}

/** Always-ample free space — disk-full paths are covered in commonTest. */
internal class UnlimitedDiskSpaceProbe : DiskSpaceProbe {
    override suspend fun availableBytes(): Long = Long.MAX_VALUE
}

/**
 * Real-IO [DownloadCacheStore] backed by a JVM temp directory. Mirrors the
 * production `AndroidFileDownloadCacheStore` contract (`file://<abs path>`
 * handle, `(fileId, versionId)` keying, idempotent delete) but writes under a
 * test-controlled root so the test can assert the bytes really hit disk and are
 * really removed on eviction.
 */
internal class TempDirDownloadCacheStore(private val root: File) : DownloadCacheStore {

    private fun fileFor(fileId: String, versionId: String) =
        File(root, "${fileId}_$versionId.bin")

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
        root.mkdirs()
        val f = fileFor(fileId, versionId)
        f.writeBytes(envelope)
        return "file://${f.absolutePath}"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        fileFor(fileId, versionId).takeIf { it.exists() }?.readBytes()

    override suspend fun size(fileId: String, versionId: String): Long? =
        fileFor(fileId, versionId).takeIf { it.exists() }?.length()

    override suspend fun delete(fileId: String, versionId: String) {
        fileFor(fileId, versionId).delete()
    }

    private fun partFileFor(fileId: String, versionId: String) =
        File(root, "${fileId}_$versionId.bin.part")

    override suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray) {
        root.mkdirs()
        partFileFor(fileId, versionId).appendBytes(bytes)
    }

    override suspend fun partialSize(fileId: String, versionId: String): Long =
        partFileFor(fileId, versionId).takeIf { it.exists() }?.length() ?: 0L

    override suspend fun promotePartial(fileId: String, versionId: String): String {
        val part = partFileFor(fileId, versionId)
        val target = fileFor(fileId, versionId)
        part.renameTo(target)
        return "file://${target.absolutePath}"
    }

    override suspend fun deletePartial(fileId: String, versionId: String) {
        partFileFor(fileId, versionId).delete()
    }

    fun exists(fileId: String, versionId: String): Boolean =
        fileFor(fileId, versionId).exists()
}
