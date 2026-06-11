package com.plcoding.foldio.core.domain.session

/** A feature's hook to tear down session-scoped background work when the session is cleared (logout / token reuse / password change). */
fun interface SessionCleanupParticipant {
    suspend fun onSessionCleared()
}
