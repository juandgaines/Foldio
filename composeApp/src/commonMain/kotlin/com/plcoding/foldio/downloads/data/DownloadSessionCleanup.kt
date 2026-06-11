package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler

/** Cancels in-flight download + refresh Workers when the session is cleared. */
internal class DownloadSessionCleanup(
    private val backgroundDownloadScheduler: BackgroundDownloadScheduler,
    private val backgroundRefreshScheduler: BackgroundRefreshScheduler,
) : SessionCleanupParticipant {
    override suspend fun onSessionCleared() {
        backgroundDownloadScheduler.cancelAllDownloads()
        backgroundRefreshScheduler.cancelAll()
    }
}
