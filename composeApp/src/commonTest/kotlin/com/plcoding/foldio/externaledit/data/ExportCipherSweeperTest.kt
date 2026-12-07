package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.database.ExportJobDao
import com.plcoding.foldio.core.database.ExportJobEntity
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.externaledit.domain.ExportCipherStore
import com.plcoding.foldio.externaledit.domain.ExportJobState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Regression tests for [ExportCipherSweeper]. The bug: export staging ciphertext
 * was only ever deleted by an in-`doWork`/engine `finally`, so hard process death
 * orphaned it permanently as unclearable app data.
 *
 * The two properties that matter are opposites, so both are pinned here: an
 * orphan MUST be reaped, and a blob a live export still owns MUST NOT be — the
 * staged bytes are that export's only copy.
 */
class ExportCipherSweeperTest {

    private val dispatchers = TestDispatcherProvider()
    private val applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val fixedNow = Instant.parse("2026-07-15T12:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = fixedNow
    }

    private val dao = FakeExportJobDao()
    private val store = FakeExportCipherStore()

    @AfterTest
    fun teardown() {
        applicationScope.cancel()
    }

    /**
     * Sweeper whose init-block boot sweep is inert, so each test drives [sweep]
     * once and the returned count is unambiguous. `dispatchers.io` is an
     * `UnconfinedTestDispatcher`, so a live scope would run the boot sweep
     * eagerly during construction and silently reap the fixture before the
     * assertion — a cancelled scope makes that `launch` a no-op instead. The boot
     * path itself is covered by [boot sweep reaps orphans without an explicit call].
     */
    private fun newSweeper() = ExportCipherSweeper(
        exportJobDao = dao,
        exportCipherStore = store,
        applicationScope = CoroutineScope(SupervisorJob()).apply { cancel() },
        dispatchers = dispatchers,
        logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
        clock = clock,
    )

    private fun seedBlob(name: String, age: kotlin.time.Duration): String {
        val handle = "/app-support/export_cipher/$name.bin"
        store.blobs[handle] = fixedNow.toEpochMilliseconds() - age.inWholeMilliseconds
        return handle
    }

    private suspend fun seedJob(jobId: String, handle: String?, state: ExportJobState) {
        dao.upsert(
            ExportJobEntity(
                jobId = jobId,
                fileId = "file-$jobId",
                versionId = "v1",
                displayName = "doc.pdf",
                mimeType = "application/pdf",
                wrappedDek = "wrap",
                localDek = "sealed",
                urlSessionTaskId = -1L,
                cipherPath = handle,
                state = state.name,
                createdAt = 1_000L,
                errorReason = null,
            ),
        )
    }

    @Test
    fun `orphaned blob past the safety floor is reaped`() = runTest {
        // The force-quit case: ciphertext staged, process died before the finally.
        val orphan = seedBlob("orphan", age = 3.hours)

        val reaped = newSweeper().sweep()

        assertEquals(1, reaped)
        assertFalse(orphan in store.blobs, "orphan should have been deleted")
    }

    @Test
    fun `blob owned by a live AWAITING_DECRYPT job is never reaped`() = runTest {
        // iOS: bytes landed, decrypt interrupted. The foreground resume scan will
        // finish this — deleting the staged ciphertext would strand the export.
        val live = seedBlob("live-job", age = 3.hours)
        seedJob("live-job", live, ExportJobState.AWAITING_DECRYPT)

        val reaped = newSweeper().sweep()

        assertEquals(0, reaped)
        assertContains(store.blobs, live, "a live export's ciphertext must survive the sweep")
    }

    @Test
    fun `an arbitrarily old live job still defeats the age floor`() = runTest {
        // A background URLSession job can sit AWAITING_DECRYPT across launches for
        // days. Age alone would eat it — the live-row check is what saves it.
        val live = seedBlob("stale-but-live", age = 30.days)
        seedJob("stale-but-live", live, ExportJobState.AWAITING_DECRYPT)

        val reaped = newSweeper().sweep()

        assertEquals(0, reaped)
        assertContains(store.blobs, live, "age must never override the live-row check")
    }

    @Test
    fun `blob younger than the safety floor is preserved`() = runTest {
        // Covers the stage-file -> row-upsert window, and is the ONLY guard for a
        // live Android export (which writes no export_jobs row at all).
        val young = seedBlob("just-staged", age = 5.minutes)

        val reaped = newSweeper().sweep()

        assertEquals(0, reaped)
        assertContains(store.blobs, young, "a just-staged blob may belong to a live export")
    }

    @Test
    fun `blob of a terminal job is reaped once past the floor`() = runTest {
        // DONE/FAILED rows null out cipherPath, so a blob left behind is garbage.
        val leaked = seedBlob("done-job", age = 3.hours)
        seedJob("done-job", handle = null, state = ExportJobState.DONE)

        val reaped = newSweeper().sweep()

        assertEquals(1, reaped)
        assertFalse(leaked in store.blobs, "a terminal job's leaked blob is garbage")
    }

    @Test
    fun `sweep reaps orphans while sparing live blobs in the same pass`() = runTest {
        val orphan = seedBlob("orphan", age = 3.hours)
        val young = seedBlob("young", age = 1.minutes)
        val live = seedBlob("live", age = 3.hours)
        seedJob("live", live, ExportJobState.AWAITING_BYTES)

        val reaped = newSweeper().sweep()

        assertEquals(1, reaped)
        assertFalse(orphan in store.blobs)
        assertContains(store.blobs, young)
        assertContains(store.blobs, live)
    }

    @Test
    fun `a delete failure does not abort the rest of the sweep`() = runTest {
        // Best-effort: one unreadable blob must not strand the others until reboot.
        val bad = seedBlob("undeletable", age = 3.hours)
        val good = seedBlob("orphan", age = 3.hours)
        store.failDeleteFor += bad

        val reaped = newSweeper().sweep()

        assertEquals(1, reaped)
        assertTrue(bad in store.blobs)
        assertFalse(good in store.blobs, "sweep must continue past a failed delete")
    }

    @Test
    fun `sweep is a no-op when the staging dir is empty`() = runTest {
        assertEquals(0, newSweeper().sweep())
    }

    @Test
    fun `boot sweep reaps orphans without an explicit call`() = runTest {
        // The production trigger: a createdAtStart Koin single whose init-block
        // launches the sweep on the application scope. No one calls sweep() at boot.
        val orphan = seedBlob("orphan", age = 3.hours)
        val live = seedBlob("live", age = 3.hours)
        seedJob("live", live, ExportJobState.AWAITING_DECRYPT)

        ExportCipherSweeper(
            exportJobDao = dao,
            exportCipherStore = store,
            applicationScope = applicationScope,
            dispatchers = dispatchers,
            logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
            clock = clock,
        )

        assertFalse(orphan in store.blobs, "boot sweep should reap the orphan")
        assertContains(store.blobs, live, "boot sweep must spare a live export's ciphertext")
    }
}

/** In-memory [ExportCipherStore]: handle -> lastModified epoch millis. */
private class FakeExportCipherStore : ExportCipherStore {
    val blobs = mutableMapOf<String, Long>()
    val failDeleteFor = mutableSetOf<String>()

    override suspend fun listHandles(): List<String> = blobs.keys.toList()

    override suspend fun lastModifiedEpochMs(handle: String): Long? = blobs[handle]

    override suspend fun delete(handle: String) {
        if (handle in failDeleteFor) error("simulated delete failure")
        blobs.remove(handle)
    }
}

private class FakeExportJobDao : ExportJobDao {
    private val rows = mutableMapOf<String, ExportJobEntity>()

    override suspend fun upsert(entity: ExportJobEntity) {
        rows[entity.jobId] = entity
    }

    override suspend fun byJobId(jobId: String): ExportJobEntity? = rows[jobId]

    override suspend fun byTaskId(taskId: Long): ExportJobEntity? =
        rows.values.firstOrNull { it.urlSessionTaskId == taskId && it.urlSessionTaskId != -1L }

    override suspend fun pending(): List<ExportJobEntity> = rows.values
        .filter {
            it.state == ExportJobState.AWAITING_DECRYPT.name ||
                it.state == ExportJobState.AWAITING_BYTES.name
        }
        .sortedBy { it.createdAt }

    override suspend fun delete(jobId: String) {
        rows.remove(jobId)
    }

    override suspend fun deleteTerminal() {
        rows.values
            .filter { it.state == ExportJobState.DONE.name || it.state == ExportJobState.FAILED.name }
            .forEach { rows.remove(it.jobId) }
    }
}
