package com.plcoding.foldio.externaledit.data

import android.content.Context
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.domain.EditTempCleaner
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import java.io.File
import java.security.SecureRandom

/**
 * Manages the app-private, no-backup temp files that hold decrypted plaintext
 * while an external editor has a vault file open (ADR-020).
 *
 * Location: `context.noBackupFilesDir/edit_temp/<docId>`. No-backup because the
 * plaintext must never be captured in an Android Auto Backup / device-transfer
 * snapshot; app-private internal storage because decryption targets internal
 * storage only — never shared/external (ADR-020 invariants).
 *
 * The plaintext window is minimised: the file is wiped immediately after the
 * new version is sealed. Best-effort secure wipe (overwrite + delete) — on
 * modern flash the overwrite is not a guarantee, so short lifetime is the real
 * protection. Plaintext bytes are never logged.
 */
internal class EditTempStore(
    context: Context,
    // Issue 1 — consulted by [sweepOrphans] so a pending offline save-back's temp
    // is never reaped as an orphan (it's a queued local edit, not a leak).
    private val backgroundUploadScheduler: BackgroundUploadScheduler,
    // ADR-038 — a swept or cleared temp takes its save-back key with it.
    private val editKeyStore: ExternalEditKeyStore,
    private val logger: FoldioLogger,
) : EditTempCleaner {

    private val appContext = context.applicationContext
    private val random = SecureRandom()

    private val editTempDir: File
        get() = File(appContext.noBackupFilesDir, EDIT_TEMP_DIR).apply { mkdirs() }

    /** Absolute temp file for [docId]. Does not create it. */
    fun tempFileFor(docId: String): File = File(editTempDir, sanitize(docId))

    /**
     * Best-effort secure wipe: overwrite the file's bytes with random data, then
     * delete it. Swallows failures (the file may already be gone) — never throws
     * into the caller's CLOSE path.
     */
    fun wipe(file: File) {
        try {
            if (file.exists()) {
                val length = file.length()
                if (length > 0) {
                    file.outputStream().use { out ->
                        val buffer = ByteArray(WIPE_BUFFER_SIZE)
                        var remaining = length
                        while (remaining > 0) {
                            val n = minOf(remaining, buffer.size.toLong()).toInt()
                            random.nextBytes(buffer)
                            out.write(buffer, 0, n)
                            remaining -= n
                        }
                        out.flush()
                    }
                }
            }
        } catch (e: Exception) {
            logger.warn(tag = TAG, message = "secure-wipe overwrite failed for edit temp", throwable = e)
        } finally {
            runCatching { file.delete() }
        }
    }

    /**
     * Orphan sweep — called on app launch. Deletes every edit temp older than
     * [TTL_MILLIS] (editor crashed / never closed the handle, so the
     * close-listener never wiped it). Uses a plain delete (not the secure wipe):
     * the goal here is just to reclaim leaked plaintext that lingered past the
     * editing session, and a full overwrite of every stale file on a cold start
     * would add boot I/O for no extra real-world protection on flash storage.
     *
     * **Durability guard (Issue 1).** A temp whose offline save-back is still
     * queued is NOT an orphan — it's a pending local edit that must survive
     * across process death / relaunch until it syncs or its conflict is
     * resolved, even past [TTL_MILLIS] (an extended offline window). The save-back
     * is detected via [BackgroundUploadScheduler.hasPendingExternalEditUpload]
     * keyed on the docId — which IS the file name for edit temps (a UUID,
     * unchanged by [sanitize]; past-version view temps carry a sanitised `_` and
     * never have a save-back, so they reap normally).
     */
    suspend fun sweepOrphans(nowMillis: Long = System.currentTimeMillis()) {
        val dir = editTempDir
        val children = dir.listFiles() ?: return
        var swept = 0
        var preserved = 0
        for (child in children) {
            if (nowMillis - child.lastModified() >= TTL_MILLIS) {
                if (backgroundUploadScheduler.hasPendingExternalEditUpload(child.name)) {
                    preserved++
                    continue
                }
                if (runCatching { child.delete() }.getOrDefault(false)) {
                    editKeyStore.delete(child.name)
                    swept++
                }
            }
        }
        if (swept > 0) {
            logger.info(tag = TAG, message = "swept $swept orphaned edit temp(s)")
        }
        if (preserved > 0) {
            logger.info(
                tag = TAG,
                message = "preserved $preserved edit temp(s) with a still-queued save-back",
            )
        }
    }

    /**
     * Unconditional clear — deletes every edit temp (and save-back key) regardless of age. Backs the
     * Settings → "Clear cache" affordance (U5-FUNC-007): the transient decrypted
     * plaintext temp is part of the clearable cache set
     * [com.plcoding.foldio.core.data.AndroidDeviceStorageProvider] counts, so a
     * clear must reach it too. Best-effort plain delete (same rationale as
     * [sweepOrphans]) — never throws into the caller.
     */
    override suspend fun deleteAll() {
        val dir = editTempDir
        val children = dir.listFiles() ?: return
        var deleted = 0
        for (child in children) {
            if (runCatching { child.delete() }.getOrDefault(false)) deleted++
        }
        editKeyStore.clearAll()
        if (deleted > 0) {
            logger.info(tag = TAG, message = "cleared $deleted edit temp(s) on cache clear")
        }
    }

    /**
     * Document ids are server UUIDs, but defend against path traversal: strip any
     * separator so a crafted id can never escape [editTempDir].
     */
    private fun sanitize(docId: String): String =
        docId.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private companion object {
        const val EDIT_TEMP_DIR = "edit_temp"
        const val WIPE_BUFFER_SIZE = 64 * 1024

        // An external edit session is interactive; anything older than this on
        // the next launch is certainly orphaned.
        const val TTL_MILLIS = 24L * 60 * 60 * 1000 // 24h

        const val TAG = "ExternalEdit"
    }
}
