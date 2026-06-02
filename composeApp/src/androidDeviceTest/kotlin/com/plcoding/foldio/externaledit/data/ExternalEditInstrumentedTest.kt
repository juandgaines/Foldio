package com.plcoding.foldio.externaledit.data

import android.content.Context
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.filemanagement.domain.FileRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Instrumented tests for the External-Edit provider + coordinator (track D,
 * ADR-020). They assert the two security-critical contract points:
 *
 *  1. `queryDocument` / metadata reads source from the cache ONLY — the
 *     ciphertext resolver is never touched (no decryption during a query).
 *  2. A read-only / error CLOSE writes NO new version (the upload pipeline is
 *     never invoked); only a clean write-mode CLOSE mints one.
 *
 * The upload pipeline and content resolver are stubbed (see
 * [ExternalEditTestFakes]) so the test exercises the coordinator's branching,
 * not the real S3 / crypto round-trip.
 */
@RunWith(AndroidJUnit4::class)
class ExternalEditInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val silentLogger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private lateinit var resolver: RecordingFileContentResolver
    private lateinit var scheduler: RecordingBackgroundUploadScheduler
    private lateinit var cacheStore: FakeDownloadCacheStore
    private lateinit var decryptor: RecordingFileDecryptor
    private lateinit var downloadDao: FakeDownloadDao
    private lateinit var coordinator: ExternalEditCoordinator
    private lateinit var fakeFiles: FakeFileRepository

    @Before
    fun setUp() {
        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        val item = stubItem(id = "doc-1")
        resolver = RecordingFileContentResolver()
        scheduler = RecordingBackgroundUploadScheduler()
        cacheStore = FakeDownloadCacheStore()
        decryptor = RecordingFileDecryptor()
        downloadDao = FakeDownloadDao()
        val dispatchers = TestDispatchers()
        val editTempStore = EditTempStore(context, silentLogger)
        fakeFiles = FakeFileRepository(mutableMapOf("doc-1" to item))
        coordinator = ExternalEditCoordinator(
            fileRepository = fakeFiles,
            downloadCacheStore = cacheStore,
            downloadDao = downloadDao,
            fileDecryptor = decryptor,
            fileContentResolver = resolver,
            backgroundUploadScheduler = scheduler,
            editTempStore = editTempStore,
            dispatchers = dispatchers,
            logger = silentLogger,
        )

        // The OS-instantiated provider resolves these from the global Koin context.
        startKoin {
            modules(
                module {
                    single { coordinator }
                    single<FoldioLogger> { silentLogger }
                    // FoldioDocumentsProvider now also resolves DispatcherProvider
                    // and the app-lifetime scope (Phase 6c — replaces runBlocking
                    // in the close-listener with a fire-and-forget launch).
                    single<com.plcoding.foldio.core.domain.coroutines.DispatcherProvider> { dispatchers }
                    single<kotlinx.coroutines.CoroutineScope>(
                        qualifier = com.plcoding.foldio.auth.di.ApplicationScopeQualifier,
                    ) {
                        kotlinx.coroutines.CoroutineScope(
                            kotlinx.coroutines.SupervisorJob() + dispatchers.io,
                        )
                    }
                },
            )
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun queryDocument_returns_metadata_without_decrypting() {
        // queryDocument reads cached metadata only; it does not touch the
        // provider's Context, so a bare instance is sufficient here.
        val provider = FoldioDocumentsProvider()

        val cursor = provider.queryDocument("doc-1", null)
        assertTrue(cursor.moveToFirst(), "expected one metadata row")

        fun col(name: String) = cursor.getColumnIndex(name)
        assertEquals("doc-1", cursor.getString(col(Document.COLUMN_DOCUMENT_ID)))
        assertEquals("notes.txt", cursor.getString(col(Document.COLUMN_DISPLAY_NAME)))
        assertEquals("text/plain", cursor.getString(col(Document.COLUMN_MIME_TYPE)))
        assertEquals(42L, cursor.getLong(col(Document.COLUMN_SIZE)))
        // FLAG_SUPPORTS_WRITE must be set so the editor opens R/W.
        val flags = cursor.getInt(col(Document.COLUMN_FLAGS))
        assertTrue(flags and Document.FLAG_SUPPORTS_WRITE != 0, "FLAG_SUPPORTS_WRITE missing")
        cursor.close()

        // The decisive assertion: a metadata query NEVER decrypts.
        assertEquals(0, resolver.loadCount, "metadata query must not decrypt")
    }

    @Test
    fun readOnly_close_writes_no_version() = runTest {
        // Simulate the editor having opened the document (decrypt-to-temp) then
        // closing read-only / with error — the provider routes that to discard.
        val temp = coordinator.decryptToTemp("doc-1")
        assertNotNull(temp, "decrypt-to-temp should succeed for a cached item")
        assertTrue(temp.exists())

        coordinator.discard("doc-1")

        assertEquals(
            0,
            scheduler.enqueueExternalEditCount,
            "read-only/error close must not enqueue an Edit-save-back",
        )
        assertTrue(!temp.exists(), "edit temp must be wiped on discard")
    }

    @Test
    fun writeMode_close_enqueues_one_external_edit_then_leaves_temp_for_worker() = runTest {
        // Fix-7: a clean write close now ENQUEUES the Edit-save-back Worker
        // instead of running upload(...) inline. The Worker owns the wipe — the
        // coordinator must NOT wipe the temp on the happy path, otherwise the
        // Worker would race a missing file when it tries to encrypt.
        coordinator.decryptToTemp("doc-1")
        coordinator.captureNewVersion("doc-1")

        assertEquals(
            1,
            scheduler.enqueueExternalEditCount,
            "clean write close must enqueue exactly one Edit-save-back Worker",
        )
        // ZK §10: the new version MUST be sealed against the file's EXISTING id
        // (the server keeps it; sealing against a fresh id => undecryptable version).
        assertEquals(
            "doc-1",
            scheduler.lastExternalEditFileId,
            "Worker must reuse the existing file id (doc-1), not a fresh uuid",
        )
        val temp = EditTempStore(context, silentLogger).tempFileFor("doc-1")
        assertTrue(
            temp.exists(),
            "edit temp must SURVIVE the coordinator's captureNewVersion — the Worker " +
                "is now responsible for the wipe (Fix-7)",
        )
        // Clean up so subsequent tests start clean. The real Worker does this
        // in its finally block; we're skipping the real Worker here.
        EditTempStore(context, silentLogger).wipe(temp)
    }

    @Test
    fun writeMode_close_pins_open_time_versionId_against_mid_edit_cache_update() = runTest {
        // OCC contract (spec 007): baseVersionId on the new-version upload must
        // be the version we DECRYPTED at open, not whatever `currentVersionId`
        // reads at close — otherwise an SSE-driven mid-edit cache update silently
        // masks a multi-device conflict.
        //
        // Setup: open at "v-1" (stubItem default).
        coordinator.decryptToTemp("doc-1")

        // While the editor is open, Device B uploads a new version → local SSE
        // sync advances `currentVersionId` to "v-2-from-other-device". The
        // coordinator's per-doc Mutex does NOT serialize this — it only
        // serialises [decryptToTemp]/[captureNewVersion] entry points.
        val openTimeItem = fakeFiles.cached.getValue("doc-1")
        fakeFiles.cached["doc-1"] = openTimeItem.copy(currentVersionId = "v-2-from-other-device")

        coordinator.captureNewVersion("doc-1")

        assertEquals(
            1,
            scheduler.enqueueExternalEditCount,
            "write close should still enqueue an Edit-save-back",
        )
        assertEquals(
            "v-1",
            scheduler.lastExternalEditBaseVersionId,
            "baseVersionId must be the open-time versionId so the server's OCC " +
                "check (baseVersionId == file.currentVersionId) returns 409 — not " +
                "the cache-advanced v-2-from-other-device which would silently " +
                "overwrite the other device's version.",
        )
        // Wipe the surviving temp so the test directory is clean for the next case.
        val temp = EditTempStore(context, silentLogger).tempFileFor("doc-1")
        EditTempStore(context, silentLogger).wipe(temp)
    }

    @Test
    fun open_decrypts_from_cache_without_network_when_cached() = runTest {
        // S1: a download-gated file has its ciphertext envelope in the cache.
        // Both stores must be seeded: cacheStore holds the ciphertext bytes,
        // downloadDao holds the row with the wrappedDek that the post-ADR-023
        // cache-hit shortcut requires to unwrap the per-version DEK.
        cacheStore.seed("doc-1", "v-1", "ciphertext-envelope".encodeToByteArray())
        downloadDao.seedRow(fileId = "doc-1", versionId = "v-1", wrappedDek = "v1-wrap")

        val temp = coordinator.decryptToTemp("doc-1")
        assertNotNull(temp, "cache-hit decrypt should produce a temp")

        assertEquals(1, decryptor.decryptCount, "cache hit must decrypt the cached envelope locally")
        assertEquals(0, resolver.loadCount, "cache hit must NOT fetch from the network")
    }

    @Test
    fun open_falls_back_to_network_on_cache_miss() = runTest {
        // No seed → cache miss → must fall back to the network resolver.
        val temp = coordinator.decryptToTemp("doc-1")
        assertNotNull(temp, "cache-miss decrypt should still produce a temp via network")

        assertEquals(1, cacheStore.readCount, "cache must be consulted first")
        assertEquals(0, decryptor.decryptCount, "no local decrypt on a cache miss")
        assertEquals(1, resolver.loadCount, "cache miss must fall back to loadPlaintext")
    }
}
