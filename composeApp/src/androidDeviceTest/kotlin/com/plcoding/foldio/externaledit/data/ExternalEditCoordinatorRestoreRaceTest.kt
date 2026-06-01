package com.plcoding.foldio.externaledit.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.logging.FoldioLogger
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
import kotlin.test.assertNull

/**
 * Regression test for issue #178 — restore-then-edit "file not found" race.
 *
 * Scenario being defended:
 *
 *  1. User creates a file → v-1 is the current version.
 *  2. External edit mints v-2; downloads cache now holds the v-2 envelope.
 *  3. User taps Restore on v-1 → server creates v-3 (copy-on-restore).
 *     The restore's `fileRepository.refreshItem(fileId)` upsert is mid-flight;
 *     the VM's pagedItems snapshot and the local Room read can still report
 *     `currentVersionId = v-2` for a short window AFTER `restoreVersion`
 *     returns Success.
 *  4. User taps Edit immediately. SAF → `openDocument` →
 *     `coordinator.decryptToTemp(fileId)`.
 *
 * Without the fix: `decryptToTemp` reads `Item.currentVersionId` from Room
 * (= v-2), opens the cached v-2 envelope, and the editor silently shows the
 * pre-restore content. Worse: when Room has already advanced to v-3 but the
 * downloads cache hasn't, the cache-miss network fallback may fail (the v-3
 * `download-url` row isn't ready in the eventual-consistency window) and
 * `decryptToTemp` returns null — SAF then raises "file not found".
 *
 * With the fix: `decryptToTemp` routes through `freshItemForOpen(...)` which
 * ALWAYS calls `fileRepository.refreshItem` first — the server is the single
 * source of truth for `currentVersionId` at open-time. The fake's
 * `refreshItemOverride` simulates "server says v-3" landing during the open
 * call; the test asserts the decrypt happened against v-3, not the cached
 * v-2 row.
 *
 * The test deliberately covers the **happy** race path (server confirms
 * v-3, decrypt succeeds against the v-3-keyed envelope) AND the **NOT_FOUND
 * refresh-failure** path (server confirms the item is gone — must NOT silently
 * fall through to the stale cache).
 */
@RunWith(AndroidJUnit4::class)
class ExternalEditCoordinatorRestoreRaceTest {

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
    private lateinit var coordinator: ExternalEditCoordinator
    private lateinit var fakeFiles: FakeFileRepository

    @Before
    fun setUp() {
        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        // Pre-restore item state: currentVersionId = v-2 (the previously-edited
        // version that the downloads cache still holds the envelope for).
        val preRestore = stubItem(id = "doc-1", currentVersionId = "v-2")
        resolver = RecordingFileContentResolver()
        scheduler = RecordingBackgroundUploadScheduler()
        cacheStore = FakeDownloadCacheStore()
        decryptor = RecordingFileDecryptor()
        val dispatchers = TestDispatchers()
        val editTempStore = EditTempStore(context, silentLogger)
        fakeFiles = FakeFileRepository(mutableMapOf("doc-1" to preRestore))
        coordinator = ExternalEditCoordinator(
            fileRepository = fakeFiles,
            downloadCacheStore = cacheStore,
            fileDecryptor = decryptor,
            fileContentResolver = resolver,
            backgroundUploadScheduler = scheduler,
            editTempStore = editTempStore,
            dispatchers = dispatchers,
            logger = silentLogger,
        )

        startKoin {
            modules(
                module {
                    single { coordinator }
                    single<FoldioLogger> { silentLogger }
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
    fun decryptToTemp_opens_against_server_confirmed_versionId_after_restore_race() = runTest {
        // The pre-restore download cache holds v-2's envelope (this is what was
        // downloaded during the previous edit session).
        cacheStore.seed("doc-1", "v-2", "v2-envelope".encodeToByteArray())

        // Server-side restore minted v-3. The VM's pagedItems Item snapshot
        // and Room still report v-2 (the upsert is mid-flight). The server,
        // however, will return v-3 when re-asked. Simulate that with the fake:
        // `refreshItem` returns the v-3 Item and upserts it into the cache,
        // mirroring `FileRepositoryImpl.refreshItem`'s behaviour.
        val postRestore = stubItem(id = "doc-1", currentVersionId = "v-3")
        fakeFiles.refreshItemOverride = postRestore

        // The v-3 envelope is not yet in the local cache — Edit gating
        // (`isDownloaded`) returned true for the v-2-keyed row, so no fresh
        // download for v-3 ran. The coordinator therefore must fall back to
        // the network resolver, which IS keyed by versionId.
        val temp = coordinator.decryptToTemp("doc-1")
        assertNotNull(temp, "decryptToTemp should produce a temp for the just-restored v-3")

        assertEquals(
            1,
            fakeFiles.refreshItemCallCount,
            "decryptToTemp MUST refresh the item at open-time so a mid-flight " +
                "restore upsert can't leak a stale currentVersionId into the decrypt path",
        )

        // The decisive #178 assertion: the cache lookup happened for v-3 (the
        // server-confirmed current), NOT v-2 (the stale local snapshot). With
        // the fix, the lookup misses cleanly and falls through to the network
        // resolver; without the fix, the lookup would hit the seeded v-2
        // envelope and decrypt it.
        assertEquals(
            0,
            decryptor.decryptCount,
            "must NOT decrypt the stale v-2 envelope — the open should be keyed " +
                "on the server-confirmed v-3 (which has no local envelope yet)",
        )
        assertEquals(
            1,
            resolver.loadCount,
            "cache miss on v-3 must fall back to the network resolver for v-3, " +
                "NOT silently use the v-2 envelope",
        )
        assertEquals(
            "v-3",
            resolver.lastVersionId,
            "the network fetch MUST target v-3 (the server-confirmed current), " +
                "not v-2 (the stale snapshot)",
        )
    }

    @Test
    fun decryptToTemp_refuses_to_open_when_refresh_confirms_item_was_deleted() = runTest {
        // Server confirms the item is gone (NOT_FOUND). The local cache row
        // still exists (a delete that's mid-invalidate). Without the fix, the
        // open would proceed against the cached stale row and surface the
        // wrong "file not found" — the editor would either decrypt or fail
        // network-side. With the fix, NOT_FOUND on refresh short-circuits the
        // open cleanly: the user sees the OS's "file not found" sourced from
        // the right reason.
        cacheStore.seed("doc-1", "v-2", "v2-envelope".encodeToByteArray())
        fakeFiles.refreshItemError = DataError.Remote.NOT_FOUND

        val temp = coordinator.decryptToTemp("doc-1")
        assertNull(
            temp,
            "decryptToTemp must refuse to open when the server-side refresh " +
                "confirms the item no longer exists (NOT_FOUND)",
        )

        assertEquals(
            0,
            decryptor.decryptCount,
            "must NOT decrypt the stale cached envelope when the server has " +
                "deleted the item",
        )
        assertEquals(
            0,
            resolver.loadCount,
            "must NOT fall back to the network resolver when NOT_FOUND has " +
                "already been confirmed",
        )
    }

    @Test
    fun decryptToTemp_falls_back_to_cached_row_when_refresh_fails_transiently() = runTest {
        // Network blip on refresh (not NOT_FOUND). Don't immediately fail the
        // open — the cached row may still be the current version, in which
        // case the decrypt will succeed and the edit goes through.
        cacheStore.seed("doc-1", "v-2", "v2-envelope".encodeToByteArray())
        fakeFiles.refreshItemError = DataError.Remote.NO_INTERNET

        val temp = coordinator.decryptToTemp("doc-1")
        assertNotNull(
            temp,
            "a transient refresh failure must fall back to the cached row, not " +
                "immediately fail the open — the cached version may still be current",
        )

        assertEquals(
            0,
            decryptor.decryptCount,
            "post-ADR-023 the cache-hit decrypt shortcut was removed; " +
                "fallback still resolves via loadPlaintext (Phase 6c external review fix)",
        )
        assertEquals(
            1,
            resolver.loadCount,
            "transient refresh failure falls back to cached row but still " +
                "calls loadPlaintext to obtain wrappedDek for decrypt",
        )
    }
}
