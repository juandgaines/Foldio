# ADR-015: App-global batch-upload sheet — shared singleton owned by a ViewModel, not a composable or a standalone feed

**Status:** Accepted (R5.2d PR #110 — landed via post-review commits `61f0391` + `6bcfb34`, squash `037fcf0`)
**Date:** 2026-05-25
**Context PR:** #110 (R5.2d — multi-file batch upload)
**Companion:** [ADR-010](./010-rail-observes-room-flow.md) (sibling views observing one source)

---

## Context

R5.2d added multi-file batch uploads with a `BatchUploadProgressSheet` that must stay visible while the user roams the bottom-nav graph (Home / Files / Recents / Sync / Settings) — the batch is kicked off from Files but the user shouldn't lose progress by navigating away. So the sheet is mounted at the App root, above the `NavHost`.

The state behind the sheet lives in `BatchUploadAggregator` (an in-memory map of upload rows + visibility). Because the sheet is app-global and survives navigation, the aggregator was made a Koin `single`.

The R5.2d fix-loop wired three collaborators around that singleton:

- `FileBrowserViewModel` injected it to **seed rows** when a batch is picked (`beginBatch` / `addRow`).
- `BatchUploadAggregatorFeed` — a `createdAtStart` `single` (a plain, non-ViewModel class) — injected it to **feed** terminal + running events from `UploadProgressObserver`.
- `GlobalBatchUploadSheetHost` (a `@Composable`) injected it **and `UploadRepository`** via `koinInject()`, running cancel / retry / dismiss coroutines in a `rememberCoroutineScope()`.

The maintainer's PR review flagged the composable injecting a repository directly ("this is a no… delegate via viewmodel"), and, on follow-up, the broader smell: a shared mutable singleton with **no single owner**, injected wherever convenient — including a composable and a standalone non-VM class.

## Decision

`BatchUploadAggregator` stays a Koin `single` (it is legitimately app-global shared state — a factory scope would mint a fresh aggregator per screen and lose in-flight rows). **But it is injected only into the ViewModels that need it**, never into a composable or a standalone non-ViewModel class.

Concretely:

1. **`GlobalBatchUploadSheetViewModel` (new)** owns the host's state, its action surface (`onCancelAll` / `onCancelRow` / `onRetry` / `onDismiss` / `onShow`), **and** the `UploadProgressObserver` feed. `GlobalBatchUploadSheetHost` is now a thin renderer: `koinViewModel()` + `collectAsStateWithLifecycle()` + method references. No data-layer dependency reaches the composable.

2. **`BatchUploadAggregatorFeed` is deleted.** Its two collectors (`observe()` terminal + `observeRunning()`) moved into `GlobalBatchUploadSheetViewModel.init{}`. That removes the last non-VM injection site.

3. **The two injection sites that remain are both ViewModels**: `GlobalBatchUploadSheetViewModel` (reads + control + feed) and `FileBrowserViewModel` (seeds rows on pick).

### Why the feed collection runs in `init{}`, not `onStart()`

The project convention is to start observation in `onStart()` driven by `LaunchedEffect(Unit)` (see the VM-onStart pattern). This VM deliberately breaks that convention.

`BatchUploadAggregatorFeed` was originally `createdAtStart` precisely so the `UploadProgressObserver` collector started **before** any composition. Composition-timed subscription was a documented bug: a fast `UploadWorker` could go `RUNNING → SUCCEEDED` before a `LaunchedEffect`-registered collector subscribed, and `WorkManagerUploadProgressSource`'s first-emission-flush (the R5.2c ghost-snackbar-storm fix) would then classify the terminal as "historical" and drop it — leaving a sheet row stuck on "Waiting…".

`GlobalBatchUploadSheetViewModel` is constructed on the **first composition of the always-mounted host** — i.e. as soon as the user reaches the authed graph, which is well before any batch can be enqueued (that needs a later navigate-to-Files + pick). Starting collection in `init{}` therefore preserves the early-start guarantee without a standalone `createdAtStart` class.

## Consequences

**Positive**
- One owner for the app-global sheet state. The aggregator is a `single` (justified) but reachable only through ViewModels — the architecture rule "no data-layer dependency in a composable; no shared mutable state injected into non-VM classes" holds.
- `GlobalBatchUploadSheetHost` is testable/inspectable as a pure renderer; the action + feed logic sits in a unit-testable VM.
- `FileBrowserViewModel.batchUpload` (a redundant passthrough `StateFlow` over `aggregator.state`) was deleted — it had no production reader once the global host owned the surface.

**Negative / accepted trade-offs**
- Collection now starts at first composition instead of Koin-load. The only window lost: a Worker that survived **process death** and resumes+completes in the sub-second gap between Koin start and the host's first composition. That terminal hits the first-emission-flush and is dropped — but the flush is *designed* to drop prior-process Workers, and the file still surfaces via SSE on next browse. Judged a wash.
- `init{}`-based collection departs from the `onStart()` convention; justified above and documented in the VM's KDoc so a future reviewer doesn't "fix" it back.

## Alternatives considered

- **Keep the aggregator owned privately by the global VM (not a `single`), fed entirely by an `enqueued` event on `UploadProgressObserver`, with `FileBrowserViewModel` no longer touching it.** Cleaner single-ownership, but requires adding an enqueued-with-displayName stream to the observer and reworking row seeding — too large for the PR's review-fix loop. The maintainer explicitly accepted "singleton injected into the ViewModels that need it," so this was not pursued.
- **Keep `BatchUploadAggregatorFeed` as `createdAtStart`.** Rejected: it is a non-ViewModel class injecting the shared singleton — the exact pattern the review ruled out.
