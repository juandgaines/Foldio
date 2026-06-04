package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.upload.domain.PendingUpload
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * ADR-025 — Save As New reads the PRESERVED temp ciphertext (the user's
 * intended-upload bytes), NOT the base version. Pre-ADR-025 the
 * implementation called `FileContentResolver.loadPlaintext(fileId,
 * baseVersionId)` which uploaded the BASE version — semantically broken
 * because the user's edits were never preserved.
 *
 * This test fences the new contract: Save As New decrypts via
 * [com.plcoding.foldio.upload.domain.PreservedTempDecoder] and uploads
 * those bytes under a `(recovered)`-suffixed display name, no
 * `baseVersionId`, no `existingFileId`.
 */
class ConflictRepositorySaveAsNewTempTest {

    private val fileId = "f-1"
    private val plaintext = "MINE-EDITED-BYTES".encodeToByteArray()

    private val pendingQuery = RecordingPendingUploadQuery().apply {
        rows[fileId] = PendingUpload(
            uploadId = "u-$fileId",
            fileId = fileId,
            baseVersionId = "v-base",
            parentId = "parent-x",
            displayName = "report.pdf",
            mimeType = "application/pdf",
            plaintextSize = plaintext.size.toLong(),
            wrappedDek = "wrapped-dek-test",
            temporaryCipherFilePath = "/tmp/$fileId.bin",
            chunkSize = 5_242_880,
            chunkCount = 1,
        )
    }
    private val conflictDao = RecordingConflictDao().apply {
        rows[fileId] = ConflictEntity(
            fileId = fileId,
            mineVersionId = "v-mine",
            theirsVersionId = "v-theirs",
            detectionKind = "EDIT_EDIT",
            kind = null,
            status = "DETECTED",
            detectedAt = "2026-06-03T00:00:00Z",
            mineDeviceName = null,
            theirsDeviceName = null,
            mineSizeBytes = null,
            theirsSizeBytes = null,
        )
    }
    private val uploadRepo = RecordingUploadRepository().apply {
        nextUploadResult = Result.Success("upload-id-1")
    }
    private val decoder = StaticPreservedTempDecoder(plaintext)
    private val vault = AlwaysUnlockedVault()

    private val repo = ConflictRepositoryImpl(
        dao = conflictDao,
        pendingUploads = pendingQuery,
        uploadRepository = uploadRepo,
        scheduler = NoOpBackgroundUploadScheduler,
        preservedTempDecoder = decoder,
        masterKeyVault = vault,
        deviceIdProvider = FakeDeviceIdProvider,
        logger = NoOpLogger,
    )

    @Test
    fun `saveAsNew reads preserved temp and uploads as brand-new file`() = runTest {
        val result = repo.saveAsNew(fileId)
        assertIs<Result.Success<Unit>>(result)

        // Decoder was consulted exactly once for the preserved temp (NOT a
        // base-version fetch via FileContentResolver — that's the
        // semantically-broken older path).
        assertEquals(1, decoder.calls.size, "saveAsNew decrypts the preserved temp once")
        val pendingRow = decoder.calls.single()
        assertEquals(fileId, pendingRow.fileId, "decoder must be called with the pending row")
        assertEquals(
            "wrapped-dek-test",
            pendingRow.wrappedDek,
            "wrappedDek from preserved row must be forwarded to the decoder",
        )

        // Upload call shape: NEW file (no existingFileId), no baseVersionId,
        // no overwrite, no keepBothToken. fileName ends with "(recovered)".
        val call = uploadRepo.uploadCalls.single()
        assertNull(call.existingFileId, "Save As New creates a brand-new file")
        assertNull(call.baseVersionId, "Save As New must NOT send a baseVersionId")
        assertNull(call.keepBothToken, "Save As New must NOT carry a keepBothToken")
        assertEquals(false, call.overwrite, "Save As New must NOT set overwrite=true")
        assertEquals(
            "report (recovered).pdf",
            call.displayName,
            "Save As New renames to {stem} (recovered).{ext}",
        )
        assertEquals("parent-x", call.parentId, "Save As New preserves the original parent")
        assertEquals("application/pdf", call.mimeType, "Save As New preserves the original mimeType")

        // Conflict row must be deleted after a successful upload enqueue.
        assertNull(conflictDao.rows[fileId])
    }

    @Test
    fun `saveAsNew renames a file with no extension`() = runTest {
        pendingQuery.rows[fileId] = pendingQuery.rows[fileId]!!.copy(displayName = "report")
        val result = repo.saveAsNew(fileId)
        assertIs<Result.Success<Unit>>(result)
        val call = uploadRepo.uploadCalls.single()
        assertEquals(
            "report (recovered)",
            call.displayName,
            "no-extension case appends the suffix without a dot",
        )
    }

    @Test
    fun `saveAsNew renames a multi-dot file by keeping only the last extension`() = runTest {
        pendingQuery.rows[fileId] = pendingQuery.rows[fileId]!!.copy(displayName = "archive.tar.gz")
        val result = repo.saveAsNew(fileId)
        assertIs<Result.Success<Unit>>(result)
        val call = uploadRepo.uploadCalls.single()
        assertEquals(
            "archive.tar (recovered).gz",
            call.displayName,
            "multi-dot: stem is everything before the last dot",
        )
    }
}
