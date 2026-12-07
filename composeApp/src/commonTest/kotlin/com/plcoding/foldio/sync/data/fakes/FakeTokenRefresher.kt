package com.plcoding.foldio.sync.data.fakes

import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant

/**
 * Concrete [TokenRefresher] subclass that records calls and returns canned
 * outcomes. We extend the real class (rather than introducing an interface) so
 * the production constructor in
 * [com.plcoding.foldio.sync.data.KtorSyncRepository] keeps its concrete-type
 * dependency. Construction arg `authApiServiceProvider` is supplied as a
 * never-called lambda because [tryRefresh] is overridden.
 */
internal class FakeTokenRefresher : TokenRefresher(
    sessionManager = NeverCalledSessionManager,
    sessionEventBus = SessionEventBus(),
    masterKeyStore = FakeMasterKeyStore(),
    authApiServiceProvider = { error("AuthApiService must not be resolved by the fake refresher") },
    uploadRepositoryProvider = {
        error("UploadRepository must not be resolved by the fake refresher")
    },
    localDekCleanup = SessionCleanupParticipant {},
) {
    var nextOutcome: Outcome = Outcome.Failed
    var tryRefreshCallCount: Int = 0
        private set

    /**
     * The `failedAccessToken` argument of the most recent [tryRefresh] call.
     * Pins the #144 fix: the SSE call site MUST pass the session's current
     * access token (so the real refresher's "already rotated?" guard works),
     * never `null` (which short-circuits to AlreadyRotated without refreshing).
     */
    var lastFailedAccessToken: String? = null
        private set

    override suspend fun tryRefresh(failedAccessToken: String?): Outcome {
        tryRefreshCallCount++
        lastFailedAccessToken = failedAccessToken
        return nextOutcome
    }
}
