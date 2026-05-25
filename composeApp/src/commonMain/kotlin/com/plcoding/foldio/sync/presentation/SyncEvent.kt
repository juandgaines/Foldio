package com.plcoding.foldio.sync.presentation

/**
 * One-time events emitted by [SyncViewModel] (W5a-1).
 *
 * The Sync tab has no navigation or destructive flows in this PR, so the event
 * surface is intentionally minimal. The sealed interface exists to (a) keep the
 * 5-file MVVM shape consistent with the rest of the project and (b) give the
 * later W5a-2/3/4 PRs a place to add transfer-cancel / conflict-navigation
 * events without reshaping the screen.
 */
sealed interface SyncEvent
