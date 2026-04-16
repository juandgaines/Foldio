---
name: Wave 3 Sync Status Indicator Design
description: Wave 3 design cache at docs/design-cache/wave-3-sync.md — sync pill + error banner specs, 5 states, defers OFFLINE to existing banner
type: project
---

Wave 3 sync indicator design cache written 2026-04-16 at `docs/design-cache/wave-3-sync.md`.

**Decision:** hybrid chip-for-ambient / banner-for-actionable.

- `CONNECTING`, `SYNCED` (auto-hide 3s), `PAUSED`, `PAUSED-wifi` -> `FoldioSyncStatusPill`
  (new DS component, CircleShape, 28dp tall, inline below top bar).
- `ERROR` (post-backoff-exhausted) -> `FoldioSyncErrorBanner` (new DS component,
  mirrors existing OfflineBanner pattern + trailing Retry TextButton).
- `OFFLINE` -> **no new component**; reuses existing `OfflineBanner` in
  `FileBrowserScreen.kt:343-365`. Network-offline takes precedence over sync-paused
  per the documented merge rule.

**Why:** keeps the happy path clean (SYNCED pill fades out after 3s), keeps
actionable states prominent (full-width banner + Retry), avoids bolting a subtitle
onto CenterAlignedTopAppBar which already centers the folder name.

**How to apply:** when the auditor or presentation-dev revisits wave-3 UI work,
read `docs/design-cache/wave-3-sync.md` first. All tokens already exist in
FoldioTheme (primary, surfaceVariant, extended.success/warning/offline, labelMedium,
bodySmall). No colors/typography/spacing changes required. Two new DS files to
create + ~6 string resources. Figma file was read-only for this design session so
no dedicated frames exist yet — visual language inherits from Home Screen sync
status card (`7:2` dark, `311:2` light). Backfill dedicated Figma frames when
write access returns.
