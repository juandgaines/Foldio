# ADR-016: Upload-progress aggregators — why two, and why in-flight progress is local-only

**Status:** Accepted (W5a-2, PR #115)
**Date:** 2026-05-25
**Context PRs:** #115 (W5a-2 — Sync active transfers feed), R5.2d (BatchUploadAggregator)
**Companion ADRs:** ADR-015 (app-global batch-upload sheet — pending in PR #113, not yet on this branch), [ADR-014](./014-ios-26-bg-continued-processing-task.md) (iOS terminal-event bus)
**Related:** [DEV-W5a-2-003](../deviations/DEV-W5a-2-003-no-remote-progress.md) (no other-device in-flight progress)
**Supersedes (planned):** the two-aggregator duplication collapses in **W5a-5** — see "The convergence plan".

---

## TL;DR

- **In-flight upload progress is a LOCAL concern.** The Sync tab's "Transferring" section shows only **this device's** uploads. Other devices' in-flight uploads are **not** surfaced — they appear only once **committed** (the file lands via `ItemCreated` → the existing Wave-3 file-list refresh) or via the **conflict** surface.
- There are two **aggregators**: `BatchUploadAggregator` (R5.2d — the current picked batch, drives the sheet/→pill) and `SyncActivityAggregator` (W5a-2 — all of this device's in-flight uploads, continuously). Both consume **only the local upload feed** (`UploadProgressObserver`). They differ on a **lifecycle/scope** axis, not on which feed they read.

---

## Context

A file uploaded from this device produces progress on two independent channels:

- **Local feed** — `UploadProgressObserver` (Worker/BGTask): `observeRunning()` (sub-chunk fraction) + `observe()` (terminal). High-fidelity; fires even when SSE is down.
- **SSE mirror** — `SyncEvent.UploadProgress`. Spec §6.4: *"emitted on every device watching the account… clients may skip them."* The backend echoes it back to the uploading device too.

The first cut of W5a-2 consumed **both** and de-duplicated them (local-wins) so the Sync tab could show "Another device · 22%" rows. The maintainer challenged that:

> In-flight uploads are a local concern. The device doing the upload owns it and can retry it (uploads are durable / retryable from the source). Other devices don't need the live progress of an upload they can't act on — they only need to know once it's committed, or if there's a conflict.

## Decision 1 — In-flight progress is local-only

The Sync "Transferring" feed consumes **only** the local `UploadProgressObserver`. The SSE `SyncEvent.UploadProgress` mirror is **intentionally not consumed** (we exercise §6.4's "may skip"). Rationale:

- Other-device in-flight progress is **not actionable** here — you can't retry/cancel a peer's upload from this device.
- Upload **lifecycle/retry ownership** lives with the originating device + backend; uploads survive app-kill (reliability spec). Peers are passive observers of *committed* state.
- It's a **net simplification**: no SSE-echo dedup, no `OtherDevice` row type, no 60s stale-eviction, no local-first ordering — all of which existed only to reconcile the remote feed.

What other devices still learn (unchanged): a committed upload arrives as `SyncEvent.ItemCreated` → the existing Wave-3 file-list refresh; conflicts arrive via the conflict surface (W5a-4 / W5'). See [DEV-W5a-2-003](../deviations/DEV-W5a-2-003-no-remote-progress.md) for the spec §6.4 + Figma divergence record.

`SyncEvent.UploadProgress` therefore has no consumer today (parsed, logged in `SyncEventDispatcher`). The GAP-001 `fileName` field added in the first cut was reverted — the domain model carries no field nothing reads.

## Decision 2 — Why two aggregators (for now)

Both aggregators now read the **same** local feed, so the distinction is **lifecycle/scope**, not feeds:

| | `BatchUploadAggregator` (R5.2d) | `SyncActivityAggregator` (W5a-2) |
|---|---|---|
| **Question it answers** | "How is the batch I just picked going?" | "What is THIS device syncing right now?" |
| **Surface** | `BatchUploadProgressSheet` (transient bottom sheet) | Sync tab "Transferring" section |
| **Scope of the local feed** | only the uploadIds it was **seeded** with (`startBatch`) | **every** uploadId that emits progress (no seeding) |
| **Visibility model** | `dismiss()` / `show()`; visible only when N>1 | always-on; present when there are transfers |
| **Failure** | `markRowFailed`; failed rows stay in the sheet | failed rows evict (the *failed list* is W5a-3's surface) |
| **Lifetime** | per batch pick action | continuous, app-session-scoped |

Example of why they're not redundant: a single-file upload (R5.2a snackbar path) is **not** seeded into `BatchUploadAggregator` (no sheet), but `SyncActivityAggregator` shows it (it reacts to any uploadId's progress). Forcing them into one class would make one carry dead concepts.

Both are plain-Kotlin, no-Compose, `commonMain` `single`s fed from `viewModelScope` collectors, and both fold bookkeeping into one `MutableStateFlow` via atomic `update {}` CAS (no side-channel mutable map — the W5a-2 review fix, WARN-001).

## `SyncActivityAggregator` contract (local feed only)

- **Monotonic progress** — a lower fraction after a higher one is clamped to the previously-seen max (the bar never goes backwards); fraction clamped to `0f..1f`.
- **Terminal** — `Completed` → `Done`, lingers `DONE_LINGER_MS` (2s, so the 100% tick shows) then evicts; `Failed` → evicts immediately (failed list is W5a-3).
- **Ordering** — by first-seen time (stable UI list order).
- **Lazy pruning** — the Done-linger prune runs on each mutation against the injected clock; no background timer (deterministic + unit-testable).
- Removing a row never touches the DAO / upload pipeline (DUR-001) — pure view-side projection.

## The convergence plan (W5a-5)

The two-aggregator split is intentional but temporary. End-state (`replan-2026-05-07.md` → W5a-5):

- The Sync tab becomes the single detail surface for all transfer/sync state.
- `BatchUploadProgressSheet`'s heavy per-file UI is **discarded**; the batch sheet shrinks to a compact Google-Drive-style **ongoing-operations pill** that **taps through to the Sync screen**.
- `BatchUploadAggregator` stays as the *source* feeding that pill (its batch/seed/dismiss model is still right for "the upload I just kicked off"); only its presentation shrinks.
- Whether the two aggregators then literally merge is deferred to W5a-5 — this ADR's position is that they remain separate while "current batch" and "all in-flight" have different seeding/lifecycle needs, which they still do.

## Consequences

**Positive**
- Simpler model: one feed, no dedup/stale/ordering-by-origin machinery.
- Clear ownership: in-flight = the originating device; peers see committed state + conflicts only.
- Both aggregators platform-agnostic (`commonMain`, no Compose) → Android + iOS share the rules.

**Negative / watch-items**
- Diverges from spec §6.4's optional other-device progress bars and from the current Figma (phone-A "Another device" row). Tracked in DEV-W5a-2-003; designer can reconcile the Figma later.
- Two projections of the local feed until W5a-5 converges them. Anyone adding a *third* progress surface should feed an existing aggregator, not add a third.
- `SyncActivityAggregator` exposes state via a small `MappedStateFlow` (StateFlow-by-inheritance, `@OptIn(ExperimentalForInheritanceCoroutinesApi)`) because it owns no scope for a `stateIn`. Reviewed and blessed (W5a-2); the class is `private`. If it later gains a scope, prefer `.map{}.stateIn()`.
