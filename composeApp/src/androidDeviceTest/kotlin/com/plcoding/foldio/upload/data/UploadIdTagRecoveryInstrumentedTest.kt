package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadProgressSource

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Regression tests for the R5.2d uploadId-recovery bug.
 *
 * The bug: [WorkManagerUploadProgressSource] used
 * `info.tags.firstOrNull { it != UploadWorker.TAG }` to recover the
 * uploadId. `WorkInfo.tags` is a `Set<String>` with unspecified iteration
 * order, and **WorkManager auto-adds the Worker class's fully-qualified
 * name** (`com.plcoding.foldio.upload.data.UploadWorker`) as a sibling
 * tag. When `HashSet` iteration landed on the FQN first, the filter
 * returned the FQN and the observer attributed the terminal to a
 * non-existent uploadId — the sheet row for the actual upload stayed
 * stuck on `Uploading`. User-reported on a 4-file batch upload where
 * 1 of 4 rows silently failed to update.
 *
 * Fix: scheduler stamps the uploadId as a prefixed tag
 * (`uploadId:<uuid>`) and the observer reads it back via
 * [recoverUploadIdFromTags] — a deterministic lookup that survives the
 * FQN auto-tag, future tag additions, and any iteration order.
 *
 * These tests pin the contract in both directions:
 *  - the pure helper recovers the uuid regardless of iteration order or
 *    foreign tags, and returns `null` for any tag set lacking the prefix
 *  - the scheduler actually emits a `WorkInfo` carrying the prefixed tag,
 *    so the round trip end-to-end yields the original uploadId
 */
@RunWith(AndroidJUnit4::class)
class UploadIdTagRecoveryInstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    // ── pure helper ────────────────────────────────────────────────────

    @Test
    fun helper_recovers_uuid_when_prefixed_tag_present_alone() {
        val uuid = UUID.randomUUID().toString()
        val tags = setOf("${UploadWorker.UPLOAD_ID_TAG_PREFIX}$uuid")

        assertEquals(uuid, recoverUploadIdFromTags(tags))
    }

    @Test
    fun helper_recovers_uuid_when_global_tag_iterates_first() {
        val uuid = UUID.randomUUID().toString()
        // LinkedHashSet pins iteration order — global TAG comes out first.
        val tags = linkedSetOf(
            UploadWorker.TAG,
            "${UploadWorker.UPLOAD_ID_TAG_PREFIX}$uuid",
        )

        assertEquals(uuid, recoverUploadIdFromTags(tags))
    }

    @Test
    fun helper_recovers_uuid_when_worker_fqn_iterates_first() {
        // This is the exact failure mode of the R5.2d bug — the
        // WorkManager-auto-added FQN tag iterates ahead of the uuid.
        val uuid = UUID.randomUUID().toString()
        val tags = linkedSetOf(
            "com.plcoding.foldio.upload.data.UploadWorker",
            UploadWorker.TAG,
            "${UploadWorker.UPLOAD_ID_TAG_PREFIX}$uuid",
        )

        assertEquals(uuid, recoverUploadIdFromTags(tags))
    }

    @Test
    fun helper_recovers_uuid_when_prefixed_tag_iterates_last() {
        // Defensive against any future tag the scheduler or callers add.
        val uuid = UUID.randomUUID().toString()
        val tags = linkedSetOf(
            "com.plcoding.foldio.upload.data.UploadWorker",
            UploadWorker.TAG,
            "batchId:some-batch",
            "priority:high",
            "${UploadWorker.UPLOAD_ID_TAG_PREFIX}$uuid",
        )

        assertEquals(uuid, recoverUploadIdFromTags(tags))
    }

    @Test
    fun helper_returns_null_when_no_prefixed_tag_present() {
        // Foreign Worker, or a Worker enqueued by an older build before
        // the prefix existed. The observer must skip these rather than
        // attribute them to a bogus uploadId.
        val tags = setOf(
            UploadWorker.TAG,
            "com.plcoding.foldio.upload.data.UploadWorker",
            UUID.randomUUID().toString(),
        )

        assertNull(recoverUploadIdFromTags(tags))
    }

    @Test
    fun helper_returns_null_when_prefixed_tag_has_empty_payload() {
        // Defensive: someone adds `"uploadId:"` with no uuid. Without
        // the isNotEmpty guard this would emit an event keyed on the
        // empty string, which the aggregator silently drops AND the
        // running flow would attribute progress to "".
        val tags = setOf(UploadWorker.UPLOAD_ID_TAG_PREFIX)

        assertNull(recoverUploadIdFromTags(tags))
    }

    // ── round-trip with the real scheduler ─────────────────────────────

    @Test
    fun scheduler_emits_workinfo_with_prefixed_uploadid_tag() = runTest {
        val scheduler = AndroidBackgroundUploadScheduler(
            context = context,
            dispatchers = TestRunBlockingDispatchers(),
        )
        val uploadId = UUID.randomUUID().toString()

        scheduler.enqueueUpload(uploadId)

        val infos = WorkManager.getInstance(context)
            .getWorkInfosByTag(UploadWorker.TAG)
            .get()
        assertEquals(1, infos.size, "exactly one work request should be enqueued")
        val info = infos.single()

        assertTrue(
            info.tags.contains("${UploadWorker.UPLOAD_ID_TAG_PREFIX}$uploadId"),
            "WorkInfo should carry the prefixed uploadId tag — actual tags: ${info.tags}",
        )
        // Round-trip via the helper — proves scheduler + observer agree.
        val recovered = recoverUploadIdFromTags(info.tags)
        assertNotNull(recovered, "helper must recover an uploadId from a real WorkInfo")
        assertEquals(uploadId, recovered)
    }

    /**
     * Minimal blocking `DispatcherProvider` for the scheduler under test.
     * The scheduler's `enqueueUpload` does `withContext(dispatchers.io)`;
     * `Dispatchers.Unconfined` keeps the work on the calling thread so
     * `runTest` doesn't need to advance virtual time.
     */
    private class TestRunBlockingDispatchers : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }
}
