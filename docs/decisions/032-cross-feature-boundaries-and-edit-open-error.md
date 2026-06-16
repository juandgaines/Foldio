# ADR-032: Cross-feature boundaries (VM-coordinated reads, domain seams) + edit-open error surfacing

**Status:** Accepted.
**Date:** 2026-06-16.
**Specs:** 005 (File Versioning), 008 (Offline Access), 009 (Storage Management), 011 (User Settings), 014 (Reliability).
**Related:** [ADR-026](./026-edit-envelope-cache-and-offline-edit.md) (two-cache architecture — edit-open warm fetch), [ADR-031](./031-quota-exceeded-upload-recovery.md) / [ADR-015](./015-app-global-batch-upload-sheet-ownership.md) (the global consume-once signal + app-level host pattern, reused in §3). Shipped in PR #320 (Settings/Storage/Offline/Change-password redesign).

## Context

The Settings/Storage/Offline/Change-password redesign touched three features at once (settings, downloads, externaledit, versioning). External code review (human + `claude[bot]`) flagged several **feature-boundary** violations and one **reliability** gap. This ADR records the boundary decisions, because they establish patterns the team will hit again whenever one feature needs a value owned by another.

The constitution (§II) forbids `core → feature` and lateral `feature → feature` dependencies; cross-feature sharing goes through `core/*` or a domain interface. Clean Architecture also says the data layer holds no cross-feature knowledge and the composable is a pure function of state.

## Decision

### §1 — A cross-feature read is coordinated by the ViewModel, never by the data layer
The Offline list shows the downloaded copy's display version (`· v{N} ·`). The number lives in the **versioning** feature; the row lives in **downloads**. The first cut had `DownloadRepositoryImpl` inject `VersionRepository` and resolve the number itself — a lateral `downloads → versioning` data-layer dependency.

**Decision:** the **ViewModel** coordinates the lookup (presentation is the layer allowed to compose features) and passes the resolved value into the data layer as a parameter:
`DownloadRepository.queueDownload(fileId, versionId, displayName, versionNumber: Int? = null)`. The VM resolves `versionNumber` via `VersionRepository` (cache-first, refresh-on-miss) and passes it down; the number is persisted on the QUEUED row and carried to COMPLETED. The downloads data layer keeps only its pre-existing dependency on the shared `core/database` `VersionDao` as a fallback for the internal resume/refresh paths (that's shared infra, not the versioning feature).

**Rule:** when feature A's data layer needs a value owned by feature B, thread it in from the VM (which may depend on both) rather than making A's data layer depend on B. The data-layer parameter defaults to `null` so non-coordinating callers (resume, sync-retry) still compile and fall back to local data.

### §2 — Cross-feature *capabilities* cross via a narrow domain interface, not a concrete class
Settings "Clear cache" must also wipe the external-edit transient plaintext (`noBackupFilesDir/edit_temp`). The first cut had `settings/data/AndroidCacheManager` import `externaledit/data/EditTempStore` (a concrete `internal` class from a sibling feature's data layer).

**Decision:** extract a one-method domain seam **`EditTempCleaner { fun deleteAll() }`** in `externaledit/domain`; `EditTempStore` implements it; `AndroidCacheManager` + DI inject the interface (`single<EditTempCleaner> { get<EditTempStore>() }` — same singleton, interface key). Mirrors the existing `EditEnvelopeCacheStore` seam. Same principle as §1, applied to a behavior rather than a value.

### §3 — A failure that happens while the app is backgrounded surfaces via a global consume-once signal
After ADR-026/Unit 5 removed the pre-download gate, an edit/view open fetches plaintext lazily in `ExternalEditCoordinator.resolvePlaintext` — which runs on the **SAF binder thread, after the editor is foreground and Foldio is backgrounded**. A fetch/decrypt failure returned `null` → `FileNotFoundException` to the editor → **silent in Foldio** (violates "surface failures with actionable recovery"). A `replay=0` flow collected by the launching ViewModel would drop the event, because no VM is collecting while backgrounded.

**Decision:** reuse the consume-once global-signal pattern from ADR-031/ADR-015 — a Koin `single` **`ExternalEditErrorSignal`** (`StateFlow<Long?>` token + `raiseOpenFailed()`/`consume()`); the coordinator raises it on the failure `null`-returns; an app-level **`GlobalExternalEditErrorHost`** (mounted once in `App.kt` on the root snackbar host) shows one snackbar when the user is back in Foldio, then consumes it. The signal carries **no filename/PII** (generic copy `external_edit_open_failed`), matching the no-PII rule for process-wide signals. iOS never raises it (its external editor is a no-op), so the commonMain signal + host are inert there.

**Rule:** any async failure that completes while the app is backgrounded (SAF/binder callbacks, OS-scheduled work surfacing to UI) needs a *durable* consume-once signal + app-level host, not a transient flow collected by a screen VM.

### §4 — Spec alignment: change-password success is two-phase ("check your email"), not "changed"
`POST /auth/password-change` returns `202` and only **stages** the new credential; the user must confirm via an emailed link (`/auth/password-change/confirm`). The Figma success frame showed a "Master password changed" snackbar, which the AC doc had already flagged (CONFLICT-1) as premature. **Decision:** success surfaces an **Info** snackbar **"Check your email to confirm the change"** (not a green "changed"), then pops to Settings. The passphrase-saved confirmation gate is kept (the master key is unrecoverable). This is a spec-over-mock correction, recorded here because the mock will keep saying "changed".

## Consequences

- `queueDownload` gains an optional `versionNumber`; the three browse VMs (FileBrowser/Home/Recents) own a small `resolveVersionNumber(fileId, versionId)` helper. The downloads layer no longer references the versioning feature.
- One more domain seam (`EditTempCleaner`) and one shared business constant (`filemanagement/domain/EditPolicy.LARGE_EDIT_THRESHOLD_BYTES`, previously duplicated across the three VMs).
- A new global error surface for external edit/view; the dead `external_edit_download_failed` string was replaced by the no-arg `external_edit_open_failed`.
- The change-password mock and the shipped copy intentionally diverge until the backend goes synchronous (if ever) or the Figma is updated.

## Process note (not architecture)
This work was built as a 7-PR stack (#320–#326). The review-fix round produced changes that cross-cut commits which keep changing up the stack, so a clean per-PR fold would have broken intermediate compilation. The stack was **collapsed into a single PR #320** (full feature force-pushed onto the bottom branch; #321–#326 closed). Lesson: deep stacks are cheap to open but expensive to revise once review comments cross commit boundaries — prefer a shallower stack (or a single PR) when the change set is tightly coupled.
