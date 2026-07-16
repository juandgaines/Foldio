package com.plcoding.foldio.externaledit.domain

/**
 * Read/reap access to the `export_cipher/` staging dir — the ciphertext an
 * in-flight "Download to Files/Downloads" export streams into before it is
 * decrypted to the user-visible destination.
 *
 * Only the sweep-relevant subset of the store is modelled here: the writers
 * (Android `DownloadExportWorker`, iOS `IosExportEngine`) own allocation and
 * happy-path deletion themselves. This contract exists so
 * [com.plcoding.foldio.externaledit.data.ExportCipherSweeper] can reap what
 * hard process death orphans, without either engine leaking into commonMain.
 *
 * Platform layouts (both durable, NOT the OS-reclaimable cache dir — the OS must
 * not delete staged ciphertext mid-export):
 *  - Android — `filesDir/export_cipher/<uuid>.bin`
 *  - iOS     — `ApplicationSupport/export_cipher/<jobId>.bin`
 *
 * A handle is the file's **raw absolute path**, deliberately with no `file://`
 * prefix (unlike [com.plcoding.foldio.upload.data.TempCipherStore]): it is
 * compared directly against `ExportJobEntity.cipherPath` to decide whether a blob
 * still belongs to a live export, so the two must be byte-identical.
 */
interface ExportCipherStore {

    /**
     * Absolute paths of every staged blob currently on disk. Empty when the
     * directory is absent — listing must never create it.
     */
    suspend fun listHandles(): List<String>

    /**
     * Last-modified time of [handle] in epoch millis, or null if it is gone or
     * unreadable. The sweep uses this as a safety floor so a blob written
     * between staging and its `export_jobs` upsert isn't mistaken for an orphan.
     */
    suspend fun lastModifiedEpochMs(handle: String): Long?

    /** Deletes the blob at [handle]. Idempotent. */
    suspend fun delete(handle: String)
}
