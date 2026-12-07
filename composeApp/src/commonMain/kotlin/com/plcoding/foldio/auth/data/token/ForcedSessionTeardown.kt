package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException

/**
 * Session teardown for logouts the user didn't ask for: a failed token refresh, a server
 * `SESSION_REVOKED`, or a terminal SSE 401/403. These skip the session-cleanup participants,
 * so this clears the biometric blob, cancels upload Workers and then invalidates every
 * `localDek` (ADR-038) before [SessionManager.clearSession]. Each step is best-effort so a
 * failing one can never keep the session alive.
 */
internal class ForcedSessionTeardown(
    private val sessionManager: SessionManager,
    private val masterKeyStore: MasterKeyStore,
    // Lazy: breaks the TokenRefresher ↔ HttpClient ↔ UploadApiService ↔ UploadRepository cycle.
    private val uploadRepository: Lazy<UploadRepository>,
    private val localDekCleanup: SessionCleanupParticipant,
    private val logger: FoldioLogger,
) {

    suspend fun tearDown() {
        try {
            masterKeyStore.clear()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "Biometric master-key blob not cleared on forced logout", e)
        }
        // Workers are cancelled before localDeks die so they stop cooperatively.
        try {
            uploadRepository.value.cancelAllUploads()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "Upload Workers not cancelled on forced logout", e)
        }
        try {
            localDekCleanup.onSessionCleared()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "localDek invalidation failed on forced logout", e)
        }
        sessionManager.clearSession()
    }

    private companion object {
        const val TAG = "ForcedSessionTeardown"
    }
}
