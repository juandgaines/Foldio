package com.plcoding.foldio.core.presentation.filepicker

import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant

/**
 * Drops every picked `NSURL` when the session is cleared.
 *
 * [ScopedUrlRegistry] retains the URLs of files the user picked from other
 * apps' sandboxes for the whole session. Without this, those references
 * survive logout — and on a shared device the next account inherits a
 * registry pointing at the previous user's picks.
 */
internal class PickedUrlSessionCleanup(
    private val registry: ScopedUrlRegistry,
) : SessionCleanupParticipant {
    override suspend fun onSessionCleared() = registry.clear()
}
