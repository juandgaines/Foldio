package com.plcoding.foldio.core.presentation.filepicker

import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant

/**
 * Drops every picked `NSURL` on explicit logout / password change.
 *
 * [ScopedUrlRegistry] retains the URLs of files the user picked from other
 * apps' sandboxes for the whole session. Without this, those references
 * survive logout — and on a shared device the next account inherits a
 * registry pointing at the previous user's picks.
 *
 * Only `AuthRepositoryImpl.logout()` / `confirmPasswordChange()` run
 * `SessionCleanupParticipant`s, so this does NOT fire on token reuse,
 * refresh failure, or server-pushed `SESSION_REVOKED` — those call
 * `SessionManager.clearSession()` directly. See [ScopedUrlRegistry]'s
 * lifetime notes; that gap is pre-existing and tracked separately.
 */
internal class PickedUrlSessionCleanup(
    private val registry: ScopedUrlRegistry,
) : SessionCleanupParticipant {
    override suspend fun onSessionCleared() = registry.clear()
}
