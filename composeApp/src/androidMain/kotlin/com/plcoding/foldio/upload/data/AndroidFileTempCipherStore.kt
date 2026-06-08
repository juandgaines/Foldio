package com.plcoding.foldio.upload.data

import android.content.Context
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/**
 * Android file-backed [TempCipherStore]. Replaces the test-only
 * `InMemoryTempCipherStore` in the production Android binding because
 * R5.2c's UploadWorker resumes after process death — the in-memory variant
 * loses every chunk when the app process exits and the resume fails with
 * `unknown handle: mem://...` (observed in PR #105 user testing).
 *
 * ## Location
 *
 * Files live under `context.filesDir/upload_temp_cipher/<uploadId>.bin`.
 *
 * NOT `cacheDir` even though the original [TempCipherStore] KDoc suggested
 * it — `cacheDir` is reclaimable by the OS under storage pressure, which
 * would mid-flight invalidate an in-progress upload. `filesDir` is
 * app-private and only the user / our own [delete] removes content.
 * Excluded from cloud backup via the existing `android:allowBackup="false"`
 * in the production manifest.
 *
 * ## Handle format — why only `file://`
 *
 * Always `file://<absoluteFilePath>`. Persisted as
 * `pending_uploads.temporaryCipherFilePath` so a relaunched Worker can
 * reopen exactly the same file.
 *
 * Android has two other URL schemes for content (`content://` for SAF /
 * Photo Picker, `android.resource://` for app resources), but this store
 * only ever produces `file://` because (a) we always allocate inside our
 * own `filesDir`, never via SAF, and (b) the consumer is the Worker
 * itself, not a `ContentResolver`. A `content://` handle could never
 * arrive here organically — if one did, [handleToFile] fast-fails with
 * `IllegalArgumentException` so we don't silently mis-interpret it as a
 * filesystem path.
 *
 * ## Thread + cancellation model
 *
 * All `RandomAccessFile` IO is dispatched onto [DispatcherProvider.io].
 * Cancellation is honored cooperatively via [ensureActive] checks before
 * the seek + the read/write in [append] / [read]. [delete] runs in a
 * `NonCancellable` scope so cleanup completes even if the caller's
 * coroutine is already cancelled (matches the pattern in
 * `UploadRepositoryImpl`'s temp-cleanup paths). No `runCatching` around
 * blocking IO — `try/catch (CancellationException) { throw e }` is the
 * structured-cancellation-respecting form.
 */
internal class AndroidFileTempCipherStore(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : TempCipherStore {

    override suspend fun allocate(uploadId: String): String = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        val dir = ensureDir()
        val file = File(dir, "$uploadId.bin")
        // Truncate any prior file at the same uploadId so a re-allocate
        // (e.g., retry after a crash before the resume DB row was persisted)
        // starts from zero. Resume always reads the DB-tracked offset, so an
        // empty file followed by appends from chunk 0 is correct.
        if (file.exists()) file.delete()
        file.createNewFile()
        "$SCHEME${file.absolutePath}"
    }

    override suspend fun append(handle: String, bytes: ByteArray): Unit =
        withContext(dispatchers.io) {
            currentCoroutineContext().ensureActive()
            val file = handleToFile(handle)
            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(raf.length())
                currentCoroutineContext().ensureActive()
                raf.write(bytes)
            }
        }

    override suspend fun read(handle: String, offset: Long, length: Int): ByteArray =
        withContext(dispatchers.io) {
            currentCoroutineContext().ensureActive()
            val file = handleToFile(handle)
            val out = ByteArray(length)
            RandomAccessFile(file, "r").use { raf ->
                require(offset >= 0 && offset + length <= raf.length()) {
                    "read [$offset, ${offset + length}) out of range " +
                        "[0, ${raf.length()}) for handle $handle"
                }
                raf.seek(offset)
                currentCoroutineContext().ensureActive()
                raf.readFully(out)
            }
            out
        }

    override suspend fun size(handle: String): Long = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        handleToFile(handle).length()
    }

    /**
     * Removes the on-disk blob for [handle]. Cleanup is a finalization step
     * for both happy (success → finalize) and unhappy (cancel) paths, so it
     * runs in [NonCancellable] — if the outer scope is already cancelled
     * when the caller reaches [delete], we still want the temp file gone
     * rather than leaking on disk.
     *
     * Idempotent — a missing file (already-deleted, malformed handle) is
     * treated as success. [handleToFile] failure (non-`file://` handle) is
     * the only way to short-circuit before the actual delete and is caught
     * explicitly with `CancellationException` re-thrown per structured-
     * concurrency hygiene (`runCatching` is not safe in a suspend context
     * because it swallows `CancellationException`).
     */
    override suspend fun delete(handle: String): Unit =
        withContext(dispatchers.io + NonCancellable) {
            val file = try {
                handleToFile(handle)
            } catch (e: CancellationException) {
                throw e
            } catch (_: IllegalArgumentException) {
                // Malformed handle — nothing to delete, treat as success.
                return@withContext
            }
            file.delete()
        }

    override suspend fun listHandles(): List<String> = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        // Don't create the dir just to list it — absent dir = no blobs.
        val dir = File(context.filesDir, DIR_NAME)
        dir.listFiles()
            ?.filter { it.isFile }
            ?.map { "$SCHEME${it.absolutePath}" }
            ?: emptyList()
    }

    override suspend fun lastModifiedEpochMs(handle: String): Long? = withContext(dispatchers.io) {
        val file = try {
            handleToFile(handle)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            return@withContext null
        }
        // File.lastModified() returns 0L if the file is gone / unreadable.
        file.lastModified().takeIf { it > 0L }
    }

    private fun ensureDir(): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun handleToFile(handle: String): File {
        require(handle.startsWith(SCHEME)) {
            "handle does not look like an AndroidFileTempCipherStore path: $handle"
        }
        return File(handle.removePrefix(SCHEME))
    }

    private companion object {
        const val DIR_NAME = "upload_temp_cipher"
        const val SCHEME = "file://"
    }
}
