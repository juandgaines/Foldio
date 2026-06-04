package com.plcoding.foldio.upload.data

import app.cash.turbine.test
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Phase 3b — pins the iOS BGTask handler's contract under ADR-023
 * (per-version DEK envelope).
 *
 * ## What this test pins (and why it's a no-op on the handler itself)
 *
 * The iOS [UploadBGTaskHandler] is a thin orchestrator: per pending row,
 * it calls [com.plcoding.foldio.upload.domain.UploadRepository.resumeUpload]
 * with the Worker-slot master key and forwards the terminal outcome to
 * [IosUploadTerminalEventBus]. All chunk encryption happens in the
 * `internalUpload` pipeline at original-upload time; resume reads the
 * pre-sealed temp blob byte-for-byte and never re-seals. shared-dev's
 * Phase 3a commit (5e6ae7f) locks this in by marking the `masterKey`
 * parameter on `streamResume` as `@Suppress("UNUSED_PARAMETER")`.
 *
 * Consequently, the iOS handler needs **no** code change for AC-DEK-UPLOAD-005
 * / REG-018 / REG-024 — it already delegates correctly. The cryptographic
 * facets the team-lead briefing asked to pin (DEK unwrap, substitution
 * detection, pre-migration null, wipe-on-exit) are commonMain behaviors and
 * are already pinned by `DekEnvelopeTest` + `FileDecryptorTest` in
 * `commonTest`, which runs against the iOS klib too.
 *
 * What this test DOES add is the iOS-specific contract that a Worker-side
 * `SessionExpired` outcome (the resolution path for pre-migration
 * `wrappedDek == null` rows on reinitiate, per `UploadRepositoryImpl`
 * line 422) rides cleanly through [IosUploadTerminalEventBus] →
 * [IosUploadProgressSource] → [UploadProgressObserver]. The post-Phase-3a
 * snackbar layer reads this exact shape, so a regression here would silently
 * drop the user-visible "your upload session expired — re-upload" surface
 * for the migration window.
 *
 * The test exercises the bus directly (not the OS-managed
 * `BGContinuedProcessingTask` — that requires `xcrun simctl _simulateLaunch…`
 * lldb hooks and isn't a unit-test surface, same caveat as
 * [IosUploadProgressObserverTest]).
 */
class UploadBGTaskHandlerDekContractTest {

    @Test
    fun bgtask_surfaces_session_expired_when_resume_returns_dek_migration_failure() = runTest {
        // Mirrors the failure path the BGTask handler hits when
        // `resumeUpload` → `streamResume` → `reinitiate` returns
        // SessionExpired because the row was written pre-migration
        // (`PendingUploadEntity.wrappedDek == null`, see
        // UploadRepositoryImpl.kt:422). The handler's job at that point
        // is purely to fire the matching terminal event so the
        // foreground snackbar can prompt the re-upload.
        val source = IosUploadProgressSource(DekContractNoopDao())
        val observer = UploadProgressObserver(source)

        observer.observe().test {
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Failed(
                    uploadId = "pre-migration-row",
                    displayName = "old-upload.bin",
                    error = UploadError.SessionExpired,
                ),
            )

            val event = awaitItem()
            assertTrue(event is UploadTerminalEvent.Failed)
            assertEquals("pre-migration-row", event.uploadId)
            assertEquals("old-upload.bin", event.displayName)
            // The discriminant the foreground snackbar reads to choose the
            // "re-upload" copy over a transient-network copy.
            assertTrue(event.error is UploadError.SessionExpired)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun bgtask_resume_does_not_resubscribe_after_terminal_drain() = runTest {
        // Documents the replay = 0 contract on IosUploadTerminalEventBus
        // (ADR-014). If a future change relaxes replay so the handler
        // accidentally re-fires a prior drain's terminals on relaunch,
        // this assertion catches it. Pre-Phase-3a behavior must not
        // change: a fresh subscriber after the handler exits must NOT
        // see the earlier emission.
        val source = IosUploadProgressSource(DekContractNoopDao())
        val observer = UploadProgressObserver(source)

        IosUploadTerminalEventBus.emit(
            UploadTerminalEvent.Failed(
                uploadId = "first-drain",
                displayName = "stale.bin",
                error = UploadError.SessionExpired,
            ),
        )

        observer.observe().test {
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Completed(
                    uploadId = "second-drain",
                    displayName = "fresh.bin",
                ),
            )

            // Only the post-subscription event arrives — the "first-drain"
            // SessionExpired must not have been buffered.
            val event = awaitItem()
            assertEquals("second-drain", event.uploadId)
            assertTrue(event is UploadTerminalEvent.Completed)

            cancelAndIgnoreRemainingEvents()
        }
    }
}

/**
 * Mirrors the no-op DAO pattern from [IosUploadProgressObserverTest] — we
 * exercise the bus, not the durable activity feed, so the DAO can be inert.
 */
private class DekContractNoopDao : PendingUploadDao {
    override suspend fun upsert(entity: PendingUploadEntity) = Unit
    override suspend fun findById(uploadId: String): PendingUploadEntity? = null
    override suspend fun findByFileId(fileId: String): PendingUploadEntity? = null
    override suspend fun findAll(): List<PendingUploadEntity> = emptyList()
    override suspend fun findAllByStatus(status: String): List<PendingUploadEntity> = emptyList()
    override suspend fun findAllWithBaseVersionId(): List<PendingUploadEntity> = emptyList()
    override fun observeAll(): Flow<List<PendingUploadEntity>> = flowOf(emptyList())
    override suspend fun setLastSuccessfulChunk(uploadId: String, index: Int) = Unit
    override suspend fun setLastErrorCode(uploadId: String, code: String?) = Unit
    override suspend fun setStatus(uploadId: String, status: String) = Unit
    override suspend fun delete(uploadId: String) = Unit
}
