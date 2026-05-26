# DEV-W5a-durable-001 — Per-row × cancel on Queued rows

> **Status:** ACCEPTED (product decision) · **Date:** 2026-05-26
> **Owner:** presentation-dev · **For reconciliation by:** designer
> **Scope:** W5a durable Sync feed — Queued section rows (`SyncScreen.SyncTransferItem`, Queued variant)

## Deviation

The Figma canonical Queued frame (`docs/design-cache/sync-screenshots/phone-C-offline-queued.png`,
sync node `1444:8111`) draws a Queued row as **badge-only** — a right-aligned gray cloud-upload
glyph and **no per-row `×` cancel affordance**. The `×` is documented in the spec as a
Transferring-row affordance only (sync-rows-spec §4b).

The implementation **intentionally keeps the `×` cancel button on Queued rows** (same destructive
cancel path as the Transferring `×` → `SyncAction.OnCancelTransfer` → `UploadRepository.cancel`,
which aborts and deletes the durable `pending_uploads` record).

## Why (product call)

Aborting a stuck queued upload is genuinely valuable. A Queued upload under the durable model
(ADR-017) can sit for a long time — blocked on connectivity, Wi-Fi-only, or a Worker constraint.
Without a per-row cancel the user's only option is the section-level / batch path, which is coarser.
Giving the user a one-tap way to abandon a single queued item that they no longer want uploaded is
the right product behavior, and it reuses the exact same audited destructive cancel path the
Transferring `×` already uses (no new code path, no new risk surface).

This was flagged as **MAJOR (non-blocking, pending filter)** as finding #4 in the W5a durable-feed
designer audit. The product decision is to keep it.

## Reconciliation ask (designer)

The Figma queued row should be updated to **show the `×` cancel** so the design proof matches the
shipped behavior. Until then this row is a known, accepted deviation — not a defect. No code change
required; the design is the artifact that needs to catch up.

## Affected code

- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt`
  — `SyncTransferItem` renders the `×` `IconButton` for both Uploading and Queued variants
    (the cancel affordance is not gated on `isQueued`).
