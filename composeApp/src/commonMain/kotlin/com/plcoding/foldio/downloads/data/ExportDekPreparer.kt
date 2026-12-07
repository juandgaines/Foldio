package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.PreparedDek
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadState

/**
 * Foreground half of the Android export (ADR-038 §4): finds the version's `wrappedDek` and
 * re-seals its DEK as a `localDek` for the Worker, which never touches the master key.
 */
internal class ExportDekPreparer(
    private val downloadDao: DownloadDao,
    private val apiService: DownloadApiService,
    private val dekPreparer: BackgroundDekPreparer,
) {

    /**
     * `wrappedDek` comes from a COMPLETED download row for this exact version, else from
     * [DownloadApiService.getDownloadUrl].
     *
     * @throws IllegalStateException when the `wrappedDek` can't be resolved or the vault is locked.
     */
    suspend fun prepare(fileId: String, versionId: String): PreparedDek {
        val wrappedDek = cachedWrappedDek(fileId, versionId)
            ?: when (val r = apiService.getDownloadUrl(fileId, versionId)) {
                is Result.Success -> r.data.wrappedDek
                is Result.Failure -> error("export $fileId: wrappedDek unresolved (${r.error})")
            }
        return dekPreparer.prepareExisting(wrappedDek)
            ?: error("export $fileId: vault locked, cannot seal localDek")
    }

    private suspend fun cachedWrappedDek(fileId: String, versionId: String): String? {
        val row = downloadDao.byFileId(fileId) ?: return null
        val usable = row.state == DownloadState.COMPLETED.name &&
            row.versionId == versionId &&
            row.wrappedDek.isNotEmpty()
        return row.wrappedDek.takeIf { usable }
    }
}
