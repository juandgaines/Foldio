package com.plcoding.foldio.sync.domain

/**
 * High-level state of the SSE sync session, surfaced to the UI's sync status indicator
 * (AC-006-100..107). The finer-grained reconnect backoff state is an internal concern
 * of the repository — only these five user-facing values leak out.
 *
 * - [CONNECTING] — app launched / network returned / reconnect backoff window. Spec
 *   006 §6.3 calls this "Connecting".
 * - [SYNCED] — SSE connection is open and healthy (AC-006-101).
 * - [PAUSED] — deliberately paused: either the Wi-Fi-only gate is active on mobile
 *   data (AC-006-103) or the user hid the app / lost connectivity briefly. Distinct
 *   from [ERROR]: no retry UX needed, sync will resume automatically when the
 *   condition clears.
 * - [ERROR] — reconnect backoff exhausted or a hard failure occurred (AC-006-104).
 *   UI should offer a manual retry (AC-006-105).
 * - [OFFLINE] — no network at all. Separate from [PAUSED] so the UI can show the
 *   spec's "You're offline" banner alongside the sync indicator without conflating
 *   the two.
 */
enum class SyncStatus {
    CONNECTING,
    SYNCED,
    PAUSED,
    ERROR,
    OFFLINE,
}
