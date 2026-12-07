package com.plcoding.foldio.downloads.data

import android.Manifest
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import androidx.work.Configuration
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.externaledit.data.FakeDownloadCacheStore
import com.plcoding.foldio.externaledit.data.FakeDownloadDao
import com.plcoding.foldio.externaledit.data.RecordingFileDecryptor
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Instrumented smoke test for [DownloadExportWorker] (#298). Exercises the
 * cache-hit success path end-to-end against a real MediaStore: a COMPLETED
 * `downloads` row + a real cache `.bin` on disk means NO network fetch, the
 * DEK is opened from the work data's `localDek` via [FakeLocalDekSealer] (ADR-038), the
 * [RecordingFileDecryptor] streams fixed plaintext, and the bytes land in
 * `Download/Foldio/`.
 *
 * The post-#298 worker reads the persistent cache FILE directly (by path, not
 * `DownloadCacheStore.read(): ByteArray`, to bound memory), so the cache hit is
 * staged as a real file under `filesDir/download_cipher_cache/` rather than via
 * the in-memory [FakeDownloadCacheStore].
 *
 * Reuses the existing External-Edit / Upload Worker fakes. The injected
 * [DownloadApiService] is a subclass whose network methods error if called —
 * the cache hit must never reach them (the OkHttp client it carries is inert).
 *
 * Lives in `androidDeviceTest` (real WorkManager + real MediaStore + Koin-driven
 * Worker construction). The FGS-type manifest override + POST_NOTIFICATIONS grant
 * mirror the sibling Worker tests (see `kmp-instrumented-test-infra`).
 */
@RunWith(AndroidJUnit4::class)
class DownloadExportWorkerInstrumentedTest {

    @get:Rule
    val notificationsPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private lateinit var context: Context
    private lateinit var fakeDao: FakeDownloadDao
    private lateinit var fakeCache: FakeDownloadCacheStore
    private lateinit var sealer: FakeLocalDekSealer

    private val testDispatchers = object : DispatcherProvider {
        override val main get() = Dispatchers.Main
        override val io get() = Dispatchers.IO
        override val default get() = Dispatchers.Default
    }

    private val silentLogger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private val fileId = "doc-export-${System.nanoTime()}"
    private val versionId = "v-1"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        fakeDao = FakeDownloadDao()
        fakeCache = FakeDownloadCacheStore()
        sealer = FakeLocalDekSealer()
        // Cache hit: COMPLETED row with a non-empty DEK + a REAL cache .bin on
        // disk at the path the worker reconstructs (mirrors
        // AndroidFileDownloadCacheStore's layout). The worker reads this file
        // directly — the in-memory fakeCache is only the DI binding.
        fakeDao.seedRow(fileId, versionId, wrappedDek = "fake-wrapped-dek")
        seedCacheFile(fileId, versionId, "encrypted-envelope".encodeToByteArray())

        // A DownloadApiService whose network methods error if reached — the
        // cache hit must short-circuit before either is called. The OkHttp
        // client is never used (no request is ever issued).
        val apiService = NeverFetchApiService(HttpClient(OkHttp))

        startKoin {
            modules(
                module {
                    single<LocalDekSealer> { sealer }
                    single { apiService }
                    single<FileDecryptor> { RecordingFileDecryptor() }
                    single<DownloadDao> { fakeDao }
                    single<DownloadCacheStore> { fakeCache }
                    single { DownloadsFolderWriter(context) }
                    single<DispatcherProvider> { testDispatchers }
                    single<FoldioLogger> { silentLogger }
                }
            )
        }

        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After
    fun tearDown() {
        cleanupFoldioDownloads()
        stopKoin()
    }

    @Test
    fun export_succeeds_on_a_cache_hit_and_writes_to_downloads() = runTest {
        val displayName = "export-cachehit-${System.nanoTime()}.txt"
        val request = OneTimeWorkRequestBuilder<DownloadExportWorker>()
            .setInputData(
                workDataOf(
                    DownloadExportWorker.KEY_FILE_ID to fileId,
                    DownloadExportWorker.KEY_VERSION_ID to versionId,
                    DownloadExportWorker.KEY_DISPLAY_NAME to displayName,
                    DownloadExportWorker.KEY_MIME_TYPE to "text/plain",
                    DownloadExportWorker.KEY_LOCAL_DEK to sealer.seal(ByteArray(32) { it.toByte() }),
                )
            )
            .build()

        val wm = WorkManager.getInstance(context)
        wm.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = wm.getWorkInfoById(request.id).get()
            ?: error("getWorkInfoById returned null")
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)

        // The decrypted plaintext must be a finalized (non-pending) Foldio entry.
        val count = context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.IS_PENDING} = 0",
            arrayOf(displayName),
            null,
        )?.use { it.count } ?: 0
        assertTrue(count >= 1, "export must finalize the file in Downloads")
    }

    @Test
    fun export_fails_permanently_when_localDek_cannot_be_opened() = runTest {
        val localDek = sealer.seal(ByteArray(32) { it.toByte() })
        sealer.clear() // logout between enqueue and run

        assertEquals(
            WorkInfo.State.FAILED,
            runExport(displayName = "dead-key.txt", localDek = localDek),
            "an unopenable localDek is a permanent failure, not a retry",
        )
    }

    @Test
    fun export_fails_permanently_when_work_has_no_localDek() = runTest {
        assertEquals(
            WorkInfo.State.FAILED,
            runExport(displayName = "pre-upgrade.txt", localDek = null),
            "work queued before ADR-038 has no localDek and must fail, not retry",
        )
    }

    private fun runExport(displayName: String, localDek: String?): WorkInfo.State {
        val data = mutableListOf<Pair<String, Any?>>(
            DownloadExportWorker.KEY_FILE_ID to fileId,
            DownloadExportWorker.KEY_VERSION_ID to versionId,
            DownloadExportWorker.KEY_DISPLAY_NAME to displayName,
            DownloadExportWorker.KEY_MIME_TYPE to "text/plain",
        )
        if (localDek != null) data += DownloadExportWorker.KEY_LOCAL_DEK to localDek
        val request = OneTimeWorkRequestBuilder<DownloadExportWorker>()
            .setInputData(workDataOf(*data.toTypedArray()))
            .build()

        val wm = WorkManager.getInstance(context)
        wm.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)
        return (wm.getWorkInfoById(request.id).get() ?: error("getWorkInfoById returned null")).state
    }

    private fun cleanupFoldioDownloads() {
        context.contentResolver.delete(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf("${Environment.DIRECTORY_DOWNLOADS}/Foldio%"),
        )
        // Remove the staged cache .bin so it doesn't leak across test runs.
        File(context.filesDir, CACHE_DIR_NAME).deleteRecursively()
    }

    /** Writes a real cache .bin at the path the worker reconstructs for a hit. */
    private fun seedCacheFile(fileId: String, versionId: String, bytes: ByteArray) {
        val dir = File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
        File(dir, "${fileId}_$versionId.bin").writeBytes(bytes)
    }

    private companion object {
        // Must match DownloadExportWorker.CACHE_DIR_NAME / AndroidFileDownloadCacheStore.
        const val CACHE_DIR_NAME = "download_cipher_cache"
    }
}

/** Errors on either network call — proves the cache hit never fetches. */
private class NeverFetchApiService(httpClient: HttpClient) : DownloadApiService(httpClient) {
    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): DomainResult<DownloadUrlInfo, DataError> = error("export must not fetch on a cache hit")

    override suspend fun fetchCiphertext(url: String): DomainResult<ByteArray, DataError> =
        error("export must not fetch on a cache hit")
}

/** Opaque in-memory sealer; [clear] invalidates every localDek, like logout. */
private class FakeLocalDekSealer : LocalDekSealer {
    private val sealed = mutableMapOf<String, ByteArray>()

    override suspend fun seal(dek: ByteArray): String =
        "local-${sealed.size}".also { sealed[it] = dek.copyOf() }

    override suspend fun open(localDek: String): ByteArray? = sealed[localDek]?.copyOf()

    override suspend fun clear() = sealed.clear()
}
