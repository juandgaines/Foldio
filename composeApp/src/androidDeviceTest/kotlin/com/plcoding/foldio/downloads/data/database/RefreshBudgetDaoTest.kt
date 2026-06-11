package com.plcoding.foldio.downloads.data.database

import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.RefreshBudgetEntity
import com.plcoding.foldio.core.database.RefreshBudgetStatus

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.database.FoldioDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DAO-level test for the Phase J proactive-refresh queue (issue #199).
 *
 * Stands up the REAL [FoldioDatabase] (in-memory, bundled SQLite driver — no
 * SQLCipher native lib, so no Keystore passphrase needed) and exercises the real
 * `refresh_budget` schema via the real [RefreshBudgetDao]. Mirrors the harness
 * shape of `DownloadRepositoryIntegrationTest`.
 *
 * The headline assertion is **upsert-coalesce**: because `fileId` is the PK, an
 * SSE storm of `ITEM_UPDATED` events for the same file collapses to a single row
 * carrying the LATEST `targetVersionId` — the runner refreshes to the newest
 * server version, not each intermediate one.
 */
@RunWith(AndroidJUnit4::class)
class RefreshBudgetDaoTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private lateinit var db: FoldioDatabase
    private lateinit var dao: RefreshBudgetDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder<FoldioDatabase>(context)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.Unconfined)
            .build()
        dao = db.refreshBudgetDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        fileId: String,
        targetVersionId: String,
        status: RefreshBudgetStatus = RefreshBudgetStatus.PENDING,
        lastRefreshAt: Long? = null,
        createdAt: Long = 0L,
    ) = RefreshBudgetEntity(
        fileId = fileId,
        targetVersionId = targetVersionId,
        status = status.name,
        lastRefreshAt = lastRefreshAt,
        createdAt = createdAt,
    )

    @Test
    fun upsert_storm_for_same_file_coalesces_to_one_row_at_latest_version() = runTest {
        // Three near-simultaneous SSE ITEM_UPDATED events for the same pinned
        // file, each advancing the target version.
        dao.upsert(entity(fileId = "file-1", targetVersionId = "v2", createdAt = 100))
        dao.upsert(entity(fileId = "file-1", targetVersionId = "v3", createdAt = 200))
        dao.upsert(entity(fileId = "file-1", targetVersionId = "v4", createdAt = 300))

        val pending = dao.pending()

        // ONE row (PK coalesce), carrying the LATEST target.
        assertEquals(1, pending.size)
        assertEquals("file-1", pending.single().fileId)
        assertEquals("v4", pending.single().targetVersionId)
        assertEquals(RefreshBudgetStatus.PENDING.name, pending.single().status)
    }

    @Test
    fun pending_returns_only_pending_rows() = runTest {
        dao.upsert(entity(fileId = "pending-file", targetVersionId = "v2"))
        dao.upsert(entity(fileId = "done-file", targetVersionId = "v2", status = RefreshBudgetStatus.DONE))

        val pending = dao.pending()

        assertEquals(1, pending.size)
        assertEquals("pending-file", pending.single().fileId)
    }

    @Test
    fun observePending_emits_only_pending_rows() = runTest {
        dao.upsert(entity(fileId = "pending-file", targetVersionId = "v2"))
        dao.upsert(entity(fileId = "done-file", targetVersionId = "v2", status = RefreshBudgetStatus.DONE))

        val emitted = dao.observePending().first()

        assertEquals(1, emitted.size)
        assertEquals("pending-file", emitted.single().fileId)
    }

    @Test
    fun markDone_flips_status_and_stamps_lastRefreshAt() = runTest {
        dao.upsert(entity(fileId = "file-1", targetVersionId = "v2"))

        dao.markDone(fileId = "file-1", lastRefreshAt = 4242L)

        // No longer pending.
        assertTrue(dao.pending().isEmpty())
        val row = dao.byFileId("file-1")
        assertNotNull(row)
        assertEquals(RefreshBudgetStatus.DONE.name, row.status)
        assertEquals(4242L, row.lastRefreshAt)
        // The target survives — the next gate read uses lastRefreshAt for the
        // 5-minute rate limit.
        assertEquals("v2", row.targetVersionId)
    }

    @Test
    fun byFileId_returns_null_for_absent_file() = runTest {
        assertNull(dao.byFileId("missing"))
    }

    @Test
    fun delete_removes_the_row() = runTest {
        dao.upsert(entity(fileId = "file-1", targetVersionId = "v2"))

        dao.delete("file-1")

        assertNull(dao.byFileId("file-1"))
        assertTrue(dao.pending().isEmpty())
    }
}
