package com.plcoding.foldio.upload.data

import android.Manifest
import android.content.Context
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
import com.plcoding.foldio.core.domain.crypto.AndroidLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.EditTempStore
import com.plcoding.foldio.externaledit.data.ExternalEditKeyStore
import com.plcoding.foldio.externaledit.data.ExternalEditSaveBack
import com.plcoding.foldio.externaledit.data.InMemoryExternalEditKeyDao
import com.plcoding.foldio.externaledit.data.TestDispatchers
import com.plcoding.foldio.externaledit.data.testEditKeyStore
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Instrumented tests for [ExternalEditUploadWorker]. Pins the fix-loop 1p
 * (transient-network → retry + temp preserved) and fix-loop 1r
 * (FatalUploadProtocol → failed + temp wiped) invariants the production
 * Worker grew under ADR-026 §6, the ADR-038 save-back key lifecycle (no key →
 * retry + temp kept; every wipe drops the key row), plus the
 * default-failure-on-missing-input characterization tests for every other
 * early-return path inside `doWork`.
 *
 * Harness mirrors [UploadWorkerInstrumentedTest] exactly:
 *  - [WorkManagerTestInitHelper.initializeTestWorkManager] with
 *    [SynchronousExecutor] so `enqueue(...).result.get()` blocks until
 *    `doWork()` returns.
 *  - [WorkManagerTestInitHelper.getTestDriver].setAllConstraintsMet so the
 *    NetworkType.CONNECTED + storage-not-low constraints don't gate the
 *    Worker on an offline emulator.
 *  - [GrantPermissionRule.grant] for POST_NOTIFICATIONS so a regression in
 *    foreground-promoted notifications wouldn't slip past (no-op on
 *    API ≤ 32).
 *  - Minimal Koin graph standing up a real [ExternalEditSaveBack] (real
 *    AndroidKeyStore sealer, in-memory key rows) + [UploadRepository] +
 *    [FileRepository] + [EditTempStore] +
 *    [DispatcherProvider] + [FoldioLogger] — the Worker resolves them via
 *    `KoinComponent.by inject()`.
 *
 * Fakes ([FakeExternalEditUploadRepository], [FakeFileRepositoryForEdit],
 * [FakeDispatcherProvider], [silentLoggerForEditTest], [stubItemForEdit])
 * live in [ExternalEditUploadWorkerTestFakes] per the
 * `kmp-instrumented-test-infra` convention (extracted from the test
 * class so multiple test classes can reuse them).
 *
 * The real [EditTempStore] is used because `wipe` deletes the underlying
 * file — `tempFile.exists()` post-Worker is the canonical "was wipe
 * called?" signal, no fake wrapper required.
 */
@RunWith(AndroidJUnit4::class)
class ExternalEditUploadWorkerInstrumentedTest {

    @get:Rule
    val notificationsPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private lateinit var context: Context
    private lateinit var fakeUploadRepo: FakeExternalEditUploadRepository
    private lateinit var fakeFileRepo: FakeFileRepositoryForEdit
    private lateinit var vault: InMemoryMasterKeyVault
    private lateinit var keyDao: InMemoryExternalEditKeyDao
    private lateinit var sealer: AndroidLocalDekSealer
    private lateinit var keyStore: ExternalEditKeyStore
    private lateinit var editTempStore: EditTempStore

    /**
     * Real temp file under `context.cacheDir` created per-test. Used as the
     * `KEY_TEMP_FILE_PATH` so the Worker's `tempFile.exists()` precheck
     * passes on the happy path and so `wipe` (overwrite + delete) has a
     * real file to act on. Tests assert against `tempFile.exists()` after
     * the Worker terminates.
     */
    private lateinit var tempFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        fakeUploadRepo = FakeExternalEditUploadRepository()
        fakeFileRepo = FakeFileRepositoryForEdit()
        vault = InMemoryMasterKeyVault().apply { set(MasterKey(ByteArray(MasterKey.BYTES) { 7 })) }
        keyDao = InMemoryExternalEditKeyDao()
        sealer = AndroidLocalDekSealer(TestDispatchers())
        keyStore = testEditKeyStore(silentLoggerForEditTest, vault, keyDao, sealer)
        editTempStore = EditTempStore(
            context,
            com.plcoding.foldio.externaledit.data.RecordingBackgroundUploadScheduler(),
            keyStore,
            silentLoggerForEditTest,
        )

        // Each test starts with a populated temp file in the canonical
        // edit-temp dir (`noBackupFilesDir/edit_temp/<docId>`). Putting it
        // under EditTempStore's own dir means `wipe(tempFile)` is the same
        // code path production runs — no incidental "wrong dir" branch.
        tempFile = editTempStore.tempFileFor(DEFAULT_DOC_ID).apply {
            parentFile?.mkdirs()
            writeText("plaintext edit content")
        }

        startKoin {
            modules(
                module {
                    single<UploadRepository> { fakeUploadRepo }
                    single<FileRepository> { fakeFileRepo }
                    single { ExternalEditSaveBack(keyStore, fakeUploadRepo) }
                    single { editTempStore }
                    single<DispatcherProvider> { FakeDispatcherProvider() }
                    single<FoldioLogger> { silentLoggerForEditTest }
                }
            )
        }

        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After
    fun tearDown() {
        // Best-effort cleanup; the Worker's wipe usually handles it but the
        // failure-path tests deliberately leave the temp on disk.
        runCatching { tempFile.delete() }
        stopKoin()
    }

    // region Happy path

    @Test
    fun happy_path_returns_SUCCEEDED_and_wipes_temp() = runTest {
        prepareKey()
        fakeUploadRepo.nextExternalEditResult = DomainResult.Success("server-upload-id")

        val info = enqueueAndRun(buildDefaultInputData())
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
        assertEquals(1, fakeUploadRepo.externalEditCallCount)
        assertEquals(BASE_VERSION_ID, fakeUploadRepo.lastBaseVersionId)
        assertEquals(DEFAULT_DOC_ID, fakeUploadRepo.lastExistingFileId)
        assertFalse(tempFile.exists(), "Worker must wipe the temp on a successful save-back")
        assertNull(keyDao.rows[DEFAULT_DOC_ID], "Worker must drop the key row with the temp")
    }

    @Test
    fun happy_path_does_not_need_the_vault() = runTest {
        prepareKey()
        vault.clear()
        fakeUploadRepo.nextExternalEditResult = DomainResult.Success("server-upload-id")

        val info = enqueueAndRun(buildDefaultInputData())

        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
    }

    // endregion

    // region Missing-input early-return characterizations

    @Test
    fun missing_docId_returns_FAILED() = runTest {
        prepareKey()
        val data = workDataOf(
            // No KEY_DOC_ID.
            ExternalEditUploadWorker.KEY_TEMP_FILE_PATH to tempFile.absolutePath,
            ExternalEditUploadWorker.KEY_BASE_VERSION_ID to BASE_VERSION_ID,
        )

        val info = enqueueAndRun(data)
        assertEquals(WorkInfo.State.FAILED, info.state)
        assertEquals(
            0,
            fakeUploadRepo.externalEditCallCount,
            "Worker must early-return before calling uploadExternalEdit on missing docId",
        )
        // Per Worker source: the `finally` wipe is gated on `shouldWipeTemp`
        // (default true) and the missing-docId branch returns BEFORE the
        // `var shouldWipeTemp = true` declaration — i.e. the outer `finally`
        // never runs. Temp survives.
        assertTrue(
            tempFile.exists(),
            "Worker must early-exit before the wipe finally on missing docId",
        )
    }

    @Test
    fun missing_tempFilePath_returns_FAILED() = runTest {
        prepareKey()
        val data = workDataOf(
            ExternalEditUploadWorker.KEY_DOC_ID to DEFAULT_DOC_ID,
            // No KEY_TEMP_FILE_PATH.
            ExternalEditUploadWorker.KEY_BASE_VERSION_ID to BASE_VERSION_ID,
        )

        val info = enqueueAndRun(data)
        assertEquals(WorkInfo.State.FAILED, info.state)
        assertEquals(0, fakeUploadRepo.externalEditCallCount)
    }

    @Test
    fun missing_baseVersionId_returns_FAILED() = runTest {
        prepareKey()
        val data = workDataOf(
            ExternalEditUploadWorker.KEY_DOC_ID to DEFAULT_DOC_ID,
            ExternalEditUploadWorker.KEY_TEMP_FILE_PATH to tempFile.absolutePath,
            // No KEY_BASE_VERSION_ID.
        )

        val info = enqueueAndRun(data)
        assertEquals(WorkInfo.State.FAILED, info.state)
        assertEquals(0, fakeUploadRepo.externalEditCallCount)
    }

    /** ADR-038 + ADR-026 §6: a save-back queued with no key (e.g. pre-upgrade) must not lose the edit. */
    @Test
    fun missing_key_returns_ENQUEUED_for_retry_and_preserves_temp() = runTest {
        val info = enqueueAndRun(buildDefaultInputData())

        assertEquals(WorkInfo.State.ENQUEUED, info.state, "no key → Result.retry(), never failure")
        assertEquals(0, fakeUploadRepo.externalEditCallCount)
        assertTrue(tempFile.exists(), "Worker must keep the temp so the next edit-open re-serves it")
    }

    /** Logout cleared the device key: keep the temp, drop the dead row so the next open re-prepares. */
    @Test
    fun dead_key_returns_ENQUEUED_preserves_temp_and_drops_row() = runTest {
        prepareKey()
        sealer.clear()

        val info = enqueueAndRun(buildDefaultInputData())

        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(0, fakeUploadRepo.externalEditCallCount)
        assertTrue(tempFile.exists())
        assertNull(keyDao.rows[DEFAULT_DOC_ID], "dead row must go so ensureKey can mint a fresh one")
    }

    @Test
    fun temp_file_missing_returns_FAILED() = runTest {
        prepareKey()
        // Point KEY_TEMP_FILE_PATH at a nonexistent file. The Worker's
        // tempFile.exists() precheck must return Result.failure() before
        // reaching uploadExternalEdit.
        val nonexistent = File(context.cacheDir, "definitely-not-there-${System.nanoTime()}.bin")
        check(!nonexistent.exists()) { "test precondition violated" }
        val data = workDataOf(
            ExternalEditUploadWorker.KEY_DOC_ID to DEFAULT_DOC_ID,
            ExternalEditUploadWorker.KEY_TEMP_FILE_PATH to nonexistent.absolutePath,
            ExternalEditUploadWorker.KEY_BASE_VERSION_ID to BASE_VERSION_ID,
        )

        val info = enqueueAndRun(data)
        assertEquals(WorkInfo.State.FAILED, info.state)
        assertEquals(0, fakeUploadRepo.externalEditCallCount)
    }

    // endregion

    // region fix-loop 1p — Network failure preserves temp + retries

    /**
     * ADR-026 §6 + fix-loop 1p: the offline-edit → reconnect → 409
     * conflict path is reachable only if a transient network failure
     * during /uploads/initiate leaves the plaintext temp on disk so
     * WorkManager's retry can re-encrypt + re-fire. The pre-fix code
     * wiped on every exit ("user can re-edit") which silently destroyed
     * offline edits.
     */
    @Test
    fun network_error_returns_ENQUEUED_for_retry_and_preserves_temp() = runTest {
        prepareKey()
        fakeUploadRepo.nextExternalEditResult =
            DomainResult.Failure(UploadError.Network(DataError.Remote.NO_INTERNET))

        val info = enqueueAndRun(buildDefaultInputData())

        // WorkManager surfaces a Result.retry() as State.ENQUEUED (re-
        // scheduled), not FAILED. This mirrors the assertion shape in
        // UploadWorkerInstrumentedTest.worker_returns_retry_on_network_error.
        assertEquals(
            WorkInfo.State.ENQUEUED,
            info.state,
            "Network UploadError must map to Result.retry() — fix-loop 1p",
        )
        assertEquals(1, fakeUploadRepo.externalEditCallCount)
        assertTrue(
            tempFile.exists(),
            "Worker MUST NOT wipe the temp on a transient network failure (fix-loop 1p)",
        )
        assertNotNull(keyDao.rows[DEFAULT_DOC_ID], "the retry needs the key row")
    }

    // endregion

    // region fix-loop 1r — FatalUploadProtocol wipes temp + FAILS

    /**
     * Fix-loop 1r companion (the conflict-path commit 2027663): every
     * non-network UploadError on the Worker is terminal — Result.failure()
     * + temp wiped. INVALID_COMPLETE_REQUEST (mapped to FatalUploadProtocol
     * by the repository layer) is the canonical example: the server
     * rejected /complete because the request shape was wrong; retrying
     * with the same temp would just re-fail.
     */
    @Test
    fun fatal_upload_protocol_returns_FAILED_and_wipes_temp() = runTest {
        prepareKey()
        fakeUploadRepo.nextExternalEditResult =
            DomainResult.Failure(UploadError.FatalUploadProtocol)

        val info = enqueueAndRun(buildDefaultInputData())

        assertEquals(
            WorkInfo.State.FAILED,
            info.state,
            "FatalUploadProtocol is terminal — no Worker retry",
        )
        assertEquals(1, fakeUploadRepo.externalEditCallCount)
        assertFalse(
            tempFile.exists(),
            "Worker must wipe temp on terminal upload failure (FatalUploadProtocol)",
        )
        assertNull(keyDao.rows[DEFAULT_DOC_ID], "Worker must drop the key row with the temp")
    }

    // endregion

    // region Helpers

    private suspend fun prepareKey() {
        check(keyStore.ensureKey(DEFAULT_DOC_ID)) { "test precondition: key must be prepared" }
    }

    private fun buildDefaultInputData() = workDataOf(
        ExternalEditUploadWorker.KEY_DOC_ID to DEFAULT_DOC_ID,
        ExternalEditUploadWorker.KEY_TEMP_FILE_PATH to tempFile.absolutePath,
        ExternalEditUploadWorker.KEY_BASE_VERSION_ID to BASE_VERSION_ID,
    )

    /**
     * Build + enqueue a OneTimeWorkRequest<ExternalEditUploadWorker> with
     * [data], satisfy constraints via the test driver, and return the
     * terminal WorkInfo. Uses `SynchronousExecutor` so the call returns
     * once `doWork()` has finished.
     */
    private fun enqueueAndRun(data: androidx.work.Data): WorkInfo {
        val request = OneTimeWorkRequestBuilder<ExternalEditUploadWorker>()
            .setInputData(data)
            .addTag(ExternalEditUploadWorker.WORKER_TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)
        return workManager.getWorkInfoById(request.id).get()
            ?: error("WorkInfo missing for ${request.id}")
    }

    // endregion

    companion object {
        private const val DEFAULT_DOC_ID = "doc-1"
        private const val BASE_VERSION_ID = "v-current"
    }
}
