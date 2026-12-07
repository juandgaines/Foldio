package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.upload.domain.UploadRepository

/** Builds a real [ForcedSessionTeardown]; the upload step throws unless a repository is given. */
internal fun testForcedSessionTeardown(
    sessionManager: SessionManager,
    masterKeyStore: MasterKeyStore = FakeMasterKeyStore(),
    localDekCleanup: SessionCleanupParticipant = SessionCleanupParticipant {},
    uploadRepository: Lazy<UploadRepository> = lazy {
        error("UploadRepository is not provided by this test")
    },
): ForcedSessionTeardown = ForcedSessionTeardown(
    sessionManager = sessionManager,
    masterKeyStore = masterKeyStore,
    uploadRepository = uploadRepository,
    localDekCleanup = localDekCleanup,
    logger = NoOpLogger,
)

/** [MasterKeyStore] whose [clear] fails, to prove later teardown steps still run. */
internal class ThrowingClearMasterKeyStore(
    private val delegate: FakeMasterKeyStore = FakeMasterKeyStore(),
) : MasterKeyStore by delegate {
    override suspend fun clear() {
        throw IllegalStateException("keystore unavailable")
    }
}
