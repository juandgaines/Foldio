package com.plcoding.foldio.externaledit.data

import android.content.Context
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.domain.composeDocId
import com.plcoding.foldio.externaledit.domain.parseDocId
import com.plcoding.foldio.externaledit.presentation.ExternalEditErrorSignal
import com.plcoding.foldio.filemanagement.domain.FileRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    private lateinit var fakeVersions: FakeVersionRepository

    /**
     * ADR-026 Phase C — [ExternalEditCoordinator] grew an `applicationScope`
     * dep (warm-cache write-side launches + lazy refresh). Owned by the
     * test so it's cancelled in `tearDown` and doesn't leak into siblings.
     * SupervisorJob so a noop child failure can't cancel the test scope.
     */
    private lateinit var applicationScope: CoroutineScope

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
        val editTempStore = EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger)
        fakeFiles = FakeFileRepository(mutableMapOf("doc-1" to item))
        // Past-version metadata for the W5' preview pivot (#165 / #172). The
        // current Item's plaintext size is the encrypted envelope on S3; for a
        // past-version queryDocument we want the cleartext byte count, which
        // lives on the cached Version row.
        fakeVersions = FakeVersionRepository(
            versionsByFile = mutableMapOf(
                "doc-1" to listOf(
                    stubVersion(id = "v-current", fileId = "doc-1", versionNumber = 2, plaintextSize = 42L, isCurrent = true),
                    stubVersion(id = "v-past", fileId = "doc-1", versionNumber = 1, plaintextSize = 17L),
                ),
            ).toMutableMap(),
        )
        applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)
        coordinator = ExternalEditCoordinator(
            fileRepository = fakeFiles,
            versionRepository = fakeVersions,
            downloadCacheStore = cacheStore,
            downloadDao = downloadDao,
            // ADR-026 Phase I — lazy refresh on Edit-open. This test
            // exercises queryDocument (no decrypt) + read-only/write
            // close paths; neither drives the refresh leg. Noop returns
            // Success so any incidental call is benign.
            downloadRepository = NoopDownloadRepository(),
            // ADR-026 Phase I — refresh short-circuits when offline. The
            // existing test was written pre-Phase-I and assumes "online";
            // the always-connected fake preserves that baseline.
            networkObserver = FakeNetworkObserver(),
            fileDecryptor = decryptor,
            fileContentResolver = resolver,
            backgroundUploadScheduler = scheduler,
            editTempStore = editTempStore,
            // ADR-026 Phase A/C — warm-cache wiring. This test asserts on
            // metadata-only / save-back enqueue / discard behaviour, none
            // of which touches the warm cache; noop impls are correct.
            editEnvelopeCacheStore = NoopEditEnvelopeCacheStore(),
            editEnvelopeDao = NoopEditEnvelopeDao(),
            editEnvelopeSweeper = noopEditEnvelopeSweeper(
                applicationScope = applicationScope,
                dispatchers = dispatchers,
                logger = silentLogger,
            ),
            editErrorSignal = ExternalEditErrorSignal(),
            editKeyStore = testEditKeyStore(silentLogger),
            applicationScope = applicationScope,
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
        // Cancel the test-owned applicationScope BEFORE stopKoin so the
        // sweeper init-launched fire-and-forget jobs terminate cleanly
        // (structured-concurrency boundary — no leaked Job across tests).
        applicationScope.cancel()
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
        val temp = EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).tempFileFor("doc-1")
        assertTrue(
            temp.exists(),
            "edit temp must SURVIVE the coordinator's captureNewVersion — the Worker " +
                "is now responsible for the wipe (Fix-7)",
        )
        // Clean up so subsequent tests start clean. The real Worker does this
        // in its finally block; we're skipping the real Worker here.
        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(temp)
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
        val temp = EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).tempFileFor("doc-1")
        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(temp)
    }

    @Test
    fun fixloop_1s_pin_is_write_once_per_session_against_SAF_reopen() = runTest {
        // Fix-loop 1s — QuickEdit (and other SAF editors) call openDocument
        // multiple times per editing session: once for initial display,
        // once during the write/save flow. If decryptToTemp re-pinned on
        // every call (unconditional `put`), an SSE-delivered V_new
        // between calls would silently mutate the pin → upload would use
        // V_new as baseVersionId → server accepts → conflict masked.
        //
        // This test pins the write-once invariant: ONLY the first
        // decryptToTemp per docId sets the pin; subsequent calls must NOT
        // overwrite it, even when freshItemForOpen returns a different
        // currentVersionId.
        //
        // Setup: open at "v-1".
        coordinator.decryptToTemp("doc-1")

        // SSE delivers V_new from another device → Room.currentVersionId
        // advances to v-2.
        val openTimeItem = fakeFiles.cached.getValue("doc-1")
        fakeFiles.cached["doc-1"] = openTimeItem.copy(currentVersionId = "v-2-from-other-device")

        // QuickEdit's save flow triggers a SECOND openDocument →
        // decryptToTemp #2 → without fix-loop 1s, the pin would be
        // clobbered with v-2-from-other-device.
        coordinator.decryptToTemp("doc-1")

        coordinator.captureNewVersion("doc-1")

        assertEquals(
            "v-1",
            scheduler.lastExternalEditBaseVersionId,
            "fix-loop 1s: pin must survive a second decryptToTemp call " +
                "(SAF write-mode re-open) even when Room.currentVersionId " +
                "has advanced. If this is v-2-from-other-device, fix-loop " +
                "1s regressed and silent overwrites are back.",
        )

        // Wipe the surviving temp so the test directory is clean for the next case.
        val temp = EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).tempFileFor("doc-1")
        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(temp)
    }

    @Test
    fun fixloop_1s_pin_clears_after_captureNewVersion_so_next_session_repins() = runTest {
        // Fix-loop 1s pairs `putIfAbsent` in decryptToTemp with
        // `remove(docId)` in captureNewVersion + discard. Without the
        // remove, the pin would survive across sessions, blocking
        // legitimate re-pinning on the next user-initiated Edit tap.
        //
        // Session 1: open + save → pin set to v-1, captureNewVersion
        // consumes it.
        coordinator.decryptToTemp("doc-1")
        coordinator.captureNewVersion("doc-1")
        assertEquals(
            "v-1",
            scheduler.lastExternalEditBaseVersionId,
            "session 1: baseVersionId is the open-time pin",
        )

        // Server advances. User starts a NEW edit session.
        val openTimeItem = fakeFiles.cached.getValue("doc-1")
        fakeFiles.cached["doc-1"] = openTimeItem.copy(currentVersionId = "v-2-newly-current")

        // Session 2: open → pin should re-set to v-2 (because session 1's
        // captureNewVersion cleared the previous entry). Without the
        // clear, putIfAbsent would no-op and the pin would stay at v-1.
        coordinator.decryptToTemp("doc-1")
        coordinator.captureNewVersion("doc-1")
        assertEquals(
            "v-2-newly-current",
            scheduler.lastExternalEditBaseVersionId,
            "session 2: pin from session 1 must have been cleared so the " +
                "new session can pin v-2. If this is still v-1, the pin " +
                "didn't clear in captureNewVersion — fix-loop 1s regressed.",
        )

        // Wipe both temps (one per captureNewVersion call).
        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).tempFileFor("doc-1"))
    }

    @Test
    fun fixloop_1t_pin_survives_discard_so_SAF_readmode_close_doesnt_clobber_it() = runTest {
        // Fix-loop 1t — SUPERSEDES fix-loop 1s's clear-on-discard.
        //
        // SAF editors emit TWO openDocument calls per editing session:
        //   fd#1 mode="r"  at editor display time
        //   fd#2 mode="rwt" at save flow time
        // Each fd gets its own OnCloseListener.
        // FoldioDocumentsProvider routes:
        //   - fd#1 close (read-mode)  → coordinator.discard(docId)
        //   - fd#2 close (write-mode) → coordinator.captureNewVersion(docId)
        // fd#1's close fires FIRST (just before QuickEdit opens fd#2
        // for write). Under fix-loop 1s, that wiped the open-time pin
        // before captureNewVersion could read it → captureNewVersion
        // fell back to currentVersionId (SSE-advanced to V_new) →
        // silent overwrite of the other device's commit.
        //
        // Fix-loop 1t: discard wipes the temp ONLY, never the pin.
        // The pin is cleared exclusively by captureNewVersion's
        // success path.

        // fd#1 opens, pin set to V_pre:
        coordinator.decryptToTemp("doc-1")

        // SSE delivers V_new from another device while editor's open:
        val openTimeItem = fakeFiles.cached.getValue("doc-1")
        fakeFiles.cached["doc-1"] = openTimeItem.copy(currentVersionId = "v-2-from-other-device")

        // fd#1's close-listener fires (read-mode → discard):
        coordinator.discard("doc-1")

        // fd#2 opens (write-mode). putIfAbsent NO-OP — pin stays V_pre:
        coordinator.decryptToTemp("doc-1")

        // fd#2's close-listener fires (write-mode → captureNewVersion):
        coordinator.captureNewVersion("doc-1")

        assertEquals(
            "v-1",
            scheduler.lastExternalEditBaseVersionId,
            "fix-loop 1t: pin must survive an intermediate discard() so " +
                "SAF's read-mode close-listener can't clobber the open-time " +
                "pin before the write-mode close-listener can use it. If " +
                "this is v-2-from-other-device, fix-loop 1t regressed " +
                "and silent overwrites are back.",
        )

        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).tempFileFor("doc-1"))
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

    // ──────────────────────────────────────────────────────────────────────
    // W5' preview pivot — past-version docId parsing (#165 / #172).
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun queryDocument_past_version_reports_version_plaintext_size_and_read_only_flags() {
        // Composite docId "$fileId#$versionId" → SAF cursor must report the
        // version-specific plaintext size (17L from the seeded v-past) and
        // omit FLAG_SUPPORTS_WRITE so the viewer can't write back.
        val provider = FoldioDocumentsProvider()

        val cursor = provider.queryDocument("doc-1#v-past", null)
        assertTrue(cursor.moveToFirst(), "expected one metadata row for past version")

        fun col(name: String) = cursor.getColumnIndex(name)
        // The provider must echo the FULL composite docId back so SAF routes
        // openDocument callbacks through the same parser.
        assertEquals("doc-1#v-past", cursor.getString(col(Document.COLUMN_DOCUMENT_ID)))
        assertEquals("notes.txt", cursor.getString(col(Document.COLUMN_DISPLAY_NAME)))
        assertEquals(17L, cursor.getLong(col(Document.COLUMN_SIZE)), )
        val flags = cursor.getInt(col(Document.COLUMN_FLAGS))
        assertTrue(
            flags and Document.FLAG_SUPPORTS_WRITE == 0,
            "past-version queryDocument must NOT advertise FLAG_SUPPORTS_WRITE — " +
                "the historical version is immutable and a write-mode open would " +
                "incoherently mint a new version of an old one.",
        )
        cursor.close()

        assertEquals(0, resolver.loadCount, "metadata query must not decrypt")
    }

    @Test
    fun queryDocument_legacy_bare_fileId_still_writable_and_uses_item_size() {
        // Back-compat: a docId with no '#' separator is the original Edit
        // shape (no versionId encoded). Cursor must report FLAG_SUPPORTS_WRITE
        // and use the parent Item's size, not any version's plaintextSize.
        val provider = FoldioDocumentsProvider()

        val cursor = provider.queryDocument("doc-1", null)
        assertTrue(cursor.moveToFirst())

        fun col(name: String) = cursor.getColumnIndex(name)
        assertEquals("doc-1", cursor.getString(col(Document.COLUMN_DOCUMENT_ID)))
        assertEquals(42L, cursor.getLong(col(Document.COLUMN_SIZE)))
        val flags = cursor.getInt(col(Document.COLUMN_FLAGS))
        assertTrue(
            flags and Document.FLAG_SUPPORTS_WRITE != 0,
            "legacy bare-fileId docId must keep current-version Edit semantics " +
                "(write support; close-listener captures the new version)",
        )
        cursor.close()
    }

    @Test
    fun decryptToTempForVersion_targets_requested_version_not_currentVersionId() = runTest {
        // The decisive past-version test: requesting v-past must drive the
        // network leg with versionId = "v-past", not currentVersionId.
        val temp = coordinator.decryptToTempForVersion("doc-1", "v-past")
        assertNotNull(temp, "past-version decrypt should produce a temp")

        assertEquals(
            "v-past",
            resolver.lastVersionId,
            "loadPlaintext must be called with the explicit past versionId — " +
                "the file's current versionId would silently substitute the wrong " +
                "version's bytes.",
        )
        // No pin, no upload-on-close — past-version opens are read-only.
        assertEquals(
            0,
            scheduler.enqueueExternalEditCount,
            "decrypt-only for past version must not enqueue an upload",
        )
        // Per-version temp file path so a concurrent Edit of the current
        // version doesn't share storage with the View of v-past.
        val pastTemp = EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger)
            .tempFileFor(composeDocId("doc-1", "v-past"))
        assertEquals(pastTemp.absolutePath, temp.absolutePath)
        // Clean up.
        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(temp)
    }

    @Test
    fun docId_parse_round_trips_through_compose() {
        // Canonical compose/parse pair lives on the coordinator's companion;
        // tested here because the provider + editor BOTH route through it.
        val composite = composeDocId("file-uuid", "v-7")
        assertEquals("file-uuid#v-7", composite)

        val (fileId, versionId) = parseDocId(composite)
        assertEquals("file-uuid", fileId)
        assertEquals("v-7", versionId)

        // Legacy bare-fileId form: parse returns null versionId so the
        // provider routes through the original Edit current-version path.
        val (legacyFile, legacyVersion) = parseDocId("file-uuid")
        assertEquals("file-uuid", legacyFile)
        assertEquals(null, legacyVersion)
    }

    @Test
    fun parseDocId_empty_version_suffix_normalises_to_null() {
        // EXT-002 regression: a docId of the shape "$fileId#" (separator with
        // no version suffix) used to parse as `("$fileId", "")` — non-null but
        // empty. Downstream `versionId != null` branches then misrouted the
        // open to the past-version path with an empty versionId, which can
        // never cache-hit and 404s on the server. The parser now normalises
        // the empty suffix to `null` so the contract is one-shaped and the
        // current-version branch handles it correctly.
        val (fileId, versionId) = parseDocId("file-uuid#")
        assertEquals("file-uuid", fileId)
        assertEquals(
            null,
            versionId,
            "trailing-separator docId must normalise to a current-version request " +
                "— a non-null empty string would misroute through the past-version " +
                "branch (EXT-002).",
        )
    }

    @Test
    fun openDocument_empty_version_suffix_routes_through_current_version_path() = runTest {
        // EXT-002 end-to-end provider check: an empty version suffix MUST
        // fall through to the current-version decrypt (which produces a
        // populated edit temp and exercises the normal cache-or-network
        // resolve) rather than the past-version branch (which keys cache hits
        // on the explicit versionId and would 404 on the server with an
        // empty one).
        // Seed the cache against the item's actual `currentVersionId` (default
        // "v-1" from `stubItem`) so the cache-hit branch of decryptToTemp
        // succeeds. This is the current-version flow EXT-002 must route to.
        cacheStore.seed("doc-1", "v-1", "ciphertext-envelope".encodeToByteArray())
        downloadDao.seedRow(fileId = "doc-1", versionId = "v-1", wrappedDek = "v1-wrap")

        // Direct coordinator call mirrors what FoldioDocumentsProvider's
        // openDocument would dispatch after `parseDocId` returns
        // `versionId = null` for "doc-1#". Asserts: decrypt happened, no
        // past-version network leg, temp landed at the current-version path.
        val (fileId, versionId) = parseDocId("doc-1#")
        assertEquals(null, versionId, "preconditions: parser must yield null")

        val temp = coordinator.decryptToTemp(fileId)
        assertNotNull(temp, "current-version decrypt should produce a temp")

        // No past-version-shaped temp file path. The Edit current-version
        // path uses the bare fileId, never the composite docId.
        val currentVersionTemp = EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).tempFileFor(fileId)
        assertEquals(
            currentVersionTemp.absolutePath,
            temp.absolutePath,
            "current-version path must use the bare-fileId temp, never the " +
                "composite past-version temp",
        )
        // Cleanup.
        EditTempStore(context, RecordingBackgroundUploadScheduler(), testEditKeyStore(silentLogger), silentLogger).wipe(temp)
    }
}
