# Figma ↔ Implementation gaps — TODO backlog

> Single place to track where the **implementation diverges from Figma** (we added/changed/dropped something), and design or product follow-ups to action **later**. Created during the 4-feature program (W5a-5 / Settings / Downloads / External-Edit), 2026-05-27. Not blocking the program — these are deferred items.

## Figma is missing something the app needs (add to Figma later)

- [ ] **Offline Files — per-row evict/delete.** Frame `1650:10319` shows the offline list (name · size · "Available offline" + green cloud badge) but **no way to remove a download**. Implementation ADDS a per-row evict/delete affordance (Downloads, feature C). → Update the Figma frame to include it.
- [ ] **Sync feed hosts downloads.** The Sync frames (`1444:8111`) depict **uploads only**. Per ADR-018 the feed now shows **upload + download** rows (unified transfers). → Figma needs unified transfer rows (upload vs download direction). Designer authors a DS-atom design-cache in the meantime.
- [ ] **Ongoing-operations pill represents downloads.** W5a-5 retires `BatchUploadProgressSheet` for `FoldioOperationsPill` (`1357:8177`). The pill currently depicts **upload** progress only; per ADR-018 it must also summarise **download** progress (unified-transfers pill copy + state). → Design the download side of the pill / a combined "Syncing N items" that counts both.
- [ ] **External-Edit round-trip UX has no Figma.** No frames for: the "Edit" action in the file actions sheet, the download-then-edit progress, the editor-chooser hand-off, or a post-edit "new version created" confirmation. Most of it is system-UI-driven (SAF / ACTION_EDIT). → Spec or draw the in-app touchpoints (Edit row, gating progress, confirmation snackbar) later.
- [ ] **TopAppBar pending state — in-flight/loading variant.** When a screen's underlying data is reloading (sync-driven invalidation, manual refresh, paged refresh), the app bar today shows the static title with no indicator that work is in flight. Some screens use the pull-to-refresh DS pill, but a smaller persistent affordance on the app bar (badge / shimmer / linear progress under the title) is the canonical signal for "this view is reloading." → Figma needs a `pending`/`loading` variant of the existing app bar that we can wire on `isLoading`/`isRefreshing` states. (Phase 6c device triage, issue #9.)

## Figma shows something we changed/dropped

- [ ] **Delete account — DISCARDED.** Settings frame `1658:10525` shows a red "Delete account" row, but there is **no backend delete-account endpoint** (only `PATCH /account` for email/password). Decision: drop it from v1. → Either remove the row from Figma, or add the backend endpoint + wire the destructive flow later.

## Behaviour to pin down (Figma underspecifies)

- [ ] **Auto-lock durations.** Frame shows "Auto-lock · 1 minute". → Enumerate the full option set (e.g. Immediately / 1 min / 5 min / 15 min / Never) and confirm the lock-timer + biometric re-lock behaviour.
- [ ] **Background sync cadence.** Frame shows a "Background sync" toggle with "Foldio decides the cadence to save your battery". → Define the actual cadence/scheduling behaviour the toggle controls.
- [ ] **Storage numbers.** Frame shows "4.2 GB of 15 GB used", "Manage offline files 2.1 GB", "Clear cache 204 MB". Implementation computes real values (`GET /storage/usage` for quota; local cache size for the others). → Confirm what "Clear cache" removes (stalled temp-cipher / evictable decrypt artifacts) vs offline downloads (which evict from Offline Files).

## Future hardening (tracked, explicitly out of v1)

- [ ] **Per-version DEK envelope.** Current model seals directly under the master key with `versionId`-salted nonces (versions already independent). A per-version DEK wrapped by the KEK would enable per-version revocation/sharing. (ADR-020)
- [ ] **Proxy-FD streaming edit.** Serve editor reads/writes on demand, decrypting/re-encrypting in memory so full plaintext never hits disk; needs a chunked seekable encryption layout. (ADR-020)
- [ ] **iOS / desktop External-Edit.** iOS File Provider extension; desktop temp-file + default-app launch + filesystem watcher. Separate implementations, not shared logic. (ADR-020)
- [ ] **Background download scheduling** + concurrent-download caps. v1 downloads are foreground-only. (ADR-019)
- [ ] **Full light-mode visual QA.** The Theme picker wires System/Light/Dark now; the light color scheme exists (`FoldioColors.kt:61`) but hasn't been visually verified across all screens since the dark-only iteration. → Dedicated light-mode QA pass.
- [ ] **Full storage-management view (W8 / spec 009).** Settings only links/summarises; the detailed storage breakdown screen is later.
