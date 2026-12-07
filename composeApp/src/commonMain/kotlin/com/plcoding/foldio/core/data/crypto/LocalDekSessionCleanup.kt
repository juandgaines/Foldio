package com.plcoding.foldio.core.data.crypto

import com.plcoding.foldio.core.database.ExternalEditKeyDao
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlin.coroutines.cancellation.CancellationException

/**
 * Kills every `localDek` when the session ends (ADR-038): deletes the device sealing key,
 * then the external-edit key rows that can no longer be opened. Run by user logout
 * (`AuthRepositoryImpl`) and every forced logout (`ForcedSessionTeardown`: refresh failure,
 * SSE `SESSION_REVOKED`, terminal SSE 401/403), after Workers are cancelled.
 * Never throws: a Keystore / Keychain or Room failure is logged and must not abort logout.
 */
class LocalDekSessionCleanup(
    private val sealer: LocalDekSealer,
    private val externalEditKeyDao: ExternalEditKeyDao,
    private val logger: FoldioLogger,
) : SessionCleanupParticipant {

    override suspend fun onSessionCleared() {
        try {
            sealer.clear()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "Device sealing key not deleted at logout", e)
        }
        try {
            externalEditKeyDao.clearAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "External-edit key rows not cleared at logout", e)
        }
    }

    private companion object {
        const val TAG = "LocalDekSessionCleanup"
    }
}
