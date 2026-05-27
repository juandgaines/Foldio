# ADR-018: Unified transfers surface — uploads + downloads on the Sync screen; offline files via Settings

**Status:** Accepted (4-feature program; Phase 0.0)
**Date:** 2026-05-27
**Related:** [ADR-015](./015-app-global-batch-upload-sheet-ownership.md) (batch sheet ownership), [ADR-016](./016-upload-progress-aggregators.md) (aggregators), [ADR-017](./017-durable-sync-activity-feed.md) (durable feed), [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (downloads)

## Context
W5b was originally planned as a standalone "Downloads manager" with its own bottom-bar tab. During program planning the maintainer reframed it: **uploads and downloads are the same kind of thing — transfers — and belong on one screen.** Download progress should be "tied to the Sync screen" (the single status surface built across W5a-1..4), and the list of completed/offline files should be reachable from **Settings → Manage offline files** rather than a top-level tab.

## Decision
1. **Active transfers (uploads + downloads in progress) render together in the Sync activity feed.** The Downloads feature projects `DownloadRepository.observeDownloads()` into the existing `SyncActivityState`/`SyncScreen`, alongside the durable upload rows (ADR-017). The Sync screen is the single source of truth for in-flight transfer status.
2. **No separate Downloads bottom-bar tab.** `FoldioNavItems` is unchanged. This avoids a 6th tab and keeps navigation stable.
3. **The completed/offline-files list is a sub-screen (`OfflineFilesRoute`) reached from Settings → "Manage offline files".** It is not chrome-level; it is pushed from Settings (Figma `1650:10319`).
4. **The ongoing-operations pill (W5a-5) summarises transfers, not just uploads.** Because uploads + downloads share the feed, the docked `FoldioOperationsPill` and its "tap → Sync" affordance must represent download progress too. The Figma pill currently depicts uploads only — see the gaps backlog (`docs/pending/figma-impl-gaps.md`).

## Consequences
- Only the Downloads worktree edits `sync/presentation/*` — no cross-feature contention on the Sync screen.
- The Sync feed's row model gains a transfer *direction* (upload vs download) for icon/label; the durable upload feed (ADR-017) is untouched, downloads are an additional projected source.
- The current Figma sync frames show uploads only; the unified upload+download rows + the download-aware pill need a Figma update. The designer authors a DS-atom design-cache for the unified rows in the meantime.
- Storage/quota detail beyond the Settings summary bar (full storage-management view) remains W8 / spec 009 — out of scope here.
