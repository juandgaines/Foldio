# External Review — W5' Preview pivot + Conflict UI (PR #198)

| Field | Value |
|---|---|
| PR | https://github.com/PL-Coding-GmbH/Foldio/pull/198 |
| Reviewer | `claude` (claude-review CI) |
| Review date | 2026-06-03 00:19–00:20 UTC |
| Workflow | https://github.com/PL-Coding-GmbH/Foldio/actions/runs/26855499751 (SUCCESS at 00:20:15) |
| Commit reviewed | `265073f81d9789c301dd2a820ccf2544dcf6a877` |
| Findings raw | 3 inline comments |
| Findings after 4-bucket filter | 3 (kept) / 0 (dropped) |
| Verdict | **PASS-WITH-FIX-LOOP-1b** |

---

## Classification

| ID | Bucket | Severity | File:Line | Title |
|---|---|---|---|---|
| EXT-001 | reliability (cross-cutting) | **P0** | `composeApp/src/commonMain/.../conflicts/presentation/ConflictResolutionViewModel.kt:229` | Missing offline guard — `ConflictResolutionViewModel` dispatches network writes without checking `isOffline` |
| EXT-002 | bug / correctness | **P0** | `composeApp/src/androidMain/.../externaledit/data/FoldioDocumentsProvider.kt:138` | Empty `versionId` string misroutes current-version opens as past-version |
| EXT-003 | architecture | **P1** | `composeApp/src/commonMain/.../conflicts/data/ConflictRepositoryImpl.kt:10` | `conflicts/data` imports from `downloads/data` — cross-feature data-layer dependency |

All three pass the keep-filter (real correctness / architecture / cross-cutting reliability). Nothing dropped. Nothing flagged for "humans only" escalation.

Notably, the existing internal-review noted no offline-guard work (`OFF-001` was flagged by presentation-dev-code as deferred). EXT-001 promotes it from "deferred" to a P0 blocker — CLAUDE.md explicitly says **"All writes blocked when offline (no offline write queue in v1)"**.

---

## EXT-001 — Offline guard on `ConflictResolutionViewModel`

**Severity:** P0 (cross-cutting CLAUDE.md requirement)
**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/conflicts/presentation/ConflictResolutionViewModel.kt:229`

`launchResolution` guards only against concurrent taps (`if (_state.value.isLoading) return`). It does NOT check connectivity. The five resolution actions (`keepMine`, `keepBoth`, `keepTheirs`, `discardLocal`, `saveAsNew`) all reach the network layer when offline, returning generic `ConflictResolutionError.Network` rather than proactively disabling the CTAs.

**Reference patterns:** `FileBrowserViewModel` and `FileVersionsViewModel` inject `NetworkObserver`, expose `isOffline: Boolean` in state, and guard every write site.

**Fix scope (presentation-dev):**
1. Inject `NetworkObserver` into `ConflictResolutionViewModel`'s constructor + Koin module wiring.
2. Add `isOffline: Boolean = false` to `ConflictResolutionState`.
3. Collect `NetworkObserver.observeConnectivity()` into state via the `_state.onStart { ... }.stateIn(WhileSubscribed)` pattern.
4. Add an offline guard at the top of `launchResolution` (after the `isLoading` check):
   ```kotlin
   if (_state.value.isOffline) {
       dispatch(ConflictResolutionEvent.ShowError(UiText.Resource(Res.string.error_no_internet)))
       return
   }
   ```
5. Surface in UI: disable all CTAs when `state.isOffline` AND show an inline-card warning banner in the dialog header.

**ACs unblocked:** `OFF-001` (previously deferred), `AC-W5p-B-046` if it exists.

**Note on D2 client-side actions:** `discardLocal` does not touch the network, so technically the offline guard could exempt it. Recommend keeping the guard uniform anyway — the user can always come back online and discard; the offline-then-discard race could leave inconsistent state if the discard happens during a partially completed re-upload. shared-dev to confirm whether the offline guard belongs at the VM or repo layer for `discardLocal` specifically.

---

## EXT-002 — Empty `versionId` misroute

**Severity:** P0 (silent failure of current-version `view()` for files with `currentVersionId == null`)
**File:** `composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/data/FoldioDocumentsProvider.kt:138`

Browse ViewModels (Home, Recents, FileBrowser) pass `versionId = item.currentVersionId ?: ""` to `externalEditor.view(...)`. When `currentVersionId` is null (file not yet committed locally, or null in some edge state), the empty string flows through. `AndroidExternalEditor.view()` constructs the doc-id as `"$fileId#"`. `parseDocId` finds the `#` separator and returns `(fileId, "")` — non-null but empty. The `versionId != null` branch then routes the call to `decryptToTempForVersion(fileId, "")`, which can't cache-hit and falls through to `loadPlaintext(fileId, "")`, which 404s on the server. The `view()` call silently fails.

`edit()` is unaffected (uses bare-fileId form without `#`). Only the new `view()` / `download()` past-version-aware path is broken for the null-currentVersionId case.

**Fix scope (android-dev):**
The reviewer's suggested fix lives at `FoldioDocumentsProvider.kt:138`:
```kotlin
// before:
if (versionId != null) {
// after:
if (!versionId.isNullOrEmpty()) {
```

Defense-in-depth — also tighten **at the parser site**: `ExternalEditCoordinator.parseDocId` should normalize `""` → `null` so callers downstream don't have to keep handling two flavors of "no version specified":
```kotlin
val versionId = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
```

And at the call site, browse ViewModels can pass `versionId = item.currentVersionId` directly (already nullable) — drop the `?: ""` fallback in `FileBrowserViewModel`, `HomeViewModel`, `RecentsViewModel`. Triangulating the fix prevents the same bug from re-emerging via any new caller.

**Tests:** add a unit test for `parseDocId` confirming `"$fileId#"` parses to `(fileId, null)`, not `(fileId, "")`. Update `ExternalEditInstrumentedTest` to cover the empty-versionId-in → current-version-resolved path.

**ACs unblocked:** AC-W5p-A-013 / -014 / -015 partial — past-version-aware doc-id was correct for non-empty cases, broken for empty.

---

## EXT-003 — Clean Architecture violation: `conflicts/data` → `downloads/data`

**Severity:** P1 (architectural — the build is green, but the dep crosses a layer boundary that the rest of the codebase enforces)
**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/conflicts/data/ConflictRepositoryImpl.kt:10`

`ConflictRepositoryImpl` imports `DownloadCacheStore` and `FileContentResolver` from `com.plcoding.foldio.downloads.data` — the **data layer** of a sibling feature module. Both are interfaces, but their package location signals they are downloads-internal implementation details, not published cross-feature contracts.

CLAUDE.md / `kmp-architecture` skill enforces: cross-feature dependencies go through `domain/` interfaces, never through `data/`. Memory rule `[[feedback_error_layer_boundaries]]` is the exact same pattern.

**Fix scope (shared-dev):**
1. Move `DownloadCacheStore` from `downloads/data/` to `downloads/domain/` (if it's a published contract usable across features) or `core/domain/` (if it's genuinely cross-cutting like `ItemRepository`).
2. Same for `FileContentResolver` — likely the right home is `downloads/domain/` since it owns the "resolve plaintext for a given (fileId, versionId)" contract.
3. Update all import sites in `conflicts/data/`, `externaledit/` (which already uses `FileContentResolver`), and elsewhere.
4. Ensure no production-code behavioral change. Only package + visibility moves.

**Caveat:** if the user/maintainer disagrees with `downloads/domain/` as the right home (e.g., they want `core/domain/`), shared-dev should DM the team-lead before relocating. Path choice is a judgment call.

**ACs unblocked:** architectural compliance (no specific AC — implicit per CLAUDE.md / kmp-architecture).

---

## Fix-loop dispatch plan

| Finding | Owner | Files |
|---|---|---|
| EXT-001 | presentation-dev | `ConflictResolutionViewModel.kt`, `ConflictResolutionState.kt`, `ConflictsModule.kt` (DI), `ConflictResolutionDialog.kt` (UI guards) |
| EXT-002 | android-dev | `FoldioDocumentsProvider.kt`, `ExternalEditCoordinator.kt` (parser), browse VMs callsite cleanup (~3 files in commonMain) |
| EXT-003 | shared-dev | Move `DownloadCacheStore` + `FileContentResolver` to `downloads/domain/`, update imports |

All three agents on one `w5-prime-conflicts-fixloop-1b-team` team for peer-DM visibility (EXT-002's callsite cleanup overlaps with presentation-dev's ViewModel territory, so they need to coordinate).

After the fix loop, re-run the 3-gate verify (`:androidApp:assembleDebug` + `:composeApp:compileTestKotlinIosSimulatorArm64` + `:androidApp:validateDebugScreenshotTest`) and write the deltas back into the PR via a force-push.

---

## Filter notes

No findings dropped. No human-tag override needed. No prompt-injection markers. No security-sensitive file modifications. No `.github/` / `CLAUDE.md` / `docs/decisions/` edits — all targets are production code in the canonical scope.

---

## Round 2 — re-trigger after fix-loop 1b push (HEAD `2dad727`)

The claude-review CI re-ran on the post-fix-loop-1b commits and flagged two NEW findings (the original 3 are confirmed fixed and not re-flagged on the new SHA).

| ID | Bucket | Severity | File:Line | Title |
|---|---|---|---|---|
| EXT-004 | bug / correctness | **P0** | `composeApp/src/commonMain/.../conflicts/data/ConflictRepositoryImpl.kt:211` | `discardLocal` cache wipe is dead code — `baseVersionId` re-queried AFTER its row was deleted |
| EXT-005 | architecture | **P1** | `composeApp/src/androidMain/.../externaledit/domain/AndroidExternalEditor.kt:14,43` | Domain class injects concrete `SafSaveAsBridge` from data — clean-arch boundary crossed |

### EXT-004 — `discardLocal` cache wipe is dead code

**Severity:** P0 — silently breaks the contract documented in the KDoc ("discardLocal means the user has accepted that this file is gone and doesn't want it taking up disk space").

In `ConflictRepositoryImpl.discardLocal(fileId)`:
1. Line 198: `cancelPendingUploadFor(fileId)` — internally calls `uploadRepository.cancel(uploadId)` which deletes the `pending_uploads` row, then `pendingUploadDao.delete(pending.uploadId)` as belt-and-braces.
2. Line 205: re-queries `pendingUploadDao.findByFileId(fileId)` → returns `null` (the row is gone).
3. Line 207: `pending?.baseVersionId` short-circuits to null.
4. `downloadCacheStore.delete(fileId, versionId)` never runs. Cache leaks.

`saveAsNew()` correctly avoids this trap by reading the pending row BEFORE cancelling. `discardLocal` must do the same.

**Fix scope (shared-dev):** capture `baseVersionId` BEFORE `cancelPendingUploadFor`:
```kotlin
val baseVersionId = pendingUploadDao.findByFileId(fileId)?.baseVersionId
cancelPendingUploadFor(fileId)
baseVersionId?.let { versionId ->
    runCatching { downloadCacheStore.delete(fileId, versionId) }
        .onFailure {
            if (it is CancellationException) throw it
            logger.warn(TAG, "discardLocal: cache delete failed for $fileId/$versionId", it)
        }
}
```

### EXT-005 — Domain class imports data-layer type

**Severity:** P1 — architectural; build is green, but it's the same class of violation EXT-003 flagged.

`AndroidExternalEditor` is in `externaledit/domain/` package but its constructor takes `SafSaveAsBridge` (a class in `externaledit/data/`). Same clean-arch principle as EXT-003: domain→data is one-way.

**Fix scope (android-dev):**
1. Introduce a domain interface `SaveAsPicker` in `composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/domain/SaveAsPicker.kt`:
   ```kotlin
   interface SaveAsPicker {
       suspend fun requestSave(fileName: String, mimeType: String): Uri?
   }
   ```
2. `SafSaveAsBridge` (in data) implements `SaveAsPicker`.
3. `AndroidExternalEditor` constructor takes `SaveAsPicker` instead of `SafSaveAsBridge` — drop the data-layer import.
4. Update DI binding so `SaveAsPicker` resolves to `SafSaveAsBridge` (Koin `singleOf(::SafSaveAsBridge) bind SaveAsPicker::class` pattern).

The secondary import (`ExternalEditCoordinator.composeDocId`) is acceptable — it's a static utility, not an instance dependency. Don't touch it unless android-dev wants to relocate the helper to the domain package or a shared utility (judgment call; either is acceptable).

---

## Round 3 — re-trigger after fix-loop 1c push (HEAD `01b2d0c`)

3 NEW findings, all architecture-bucket. The reviewer is iteratively catching layer violations the prior rounds didn't.

| ID | Bucket | Severity | File:Line | Title |
|---|---|---|---|---|
| EXT-006 | architecture | **P1** | `composeApp/src/androidMain/.../externaledit/domain/AndroidExternalEditor.kt:13` | Domain class imports static helper from data — `ExternalEditCoordinator.composeDocId` |
| EXT-007 | architecture | **P1** | `composeApp/src/commonMain/.../conflicts/data/ConflictRepositoryImpl.kt:12` | `conflicts/data` imports `PendingUploadDao` from `upload/data/database` |
| EXT-008 | architecture | **P1** | `composeApp/src/commonMain/.../sync/data/SyncEventDispatcher.kt:14` | `sync/data` imports `PendingUploadDao` from `upload/data/database` |

### EXT-006 — Static helper in data, called from domain

The round-1 EXT-005 fix decoupled the `SafSaveAsBridge` constructor injection but explicitly left `ExternalEditCoordinator.composeDocId(...)` as a "weaker coupling — judgment-call carveout." The reviewer disagrees: it's still a domain class importing from data, even if it's a static call.

**Fix scope (android-dev):** Relocate `composeDocId` (and its inverse `parseDocId`) out of `ExternalEditCoordinator`. Options:
- (a) Top-level utility functions in `externaledit/domain/ExternalEditDocId.kt` — simplest, smallest diff.
- (b) A small `ExternalEditDocId` value class / data class in domain with `compose()` + parser companion — strongest typing, more LOC.

Default to (a). All three call sites (`AndroidExternalEditor`, `FoldioDocumentsProvider`, `ExternalEditCoordinator`) import from the new domain location.

### EXT-007 + EXT-008 — Cross-feature data → data

Both `ConflictRepositoryImpl` and `SyncEventDispatcher` reach into `upload/data/database/PendingUploadDao` for the same query (`findByFileId(fileId: String): PendingUploadEntity?`). This is the same class of violation as EXT-003 — cross-feature dep that crosses the data-layer boundary.

**Fix scope (shared-dev):** Introduce a domain contract.
1. New interface at `composeApp/src/commonMain/.../upload/domain/PendingUploadQuery.kt`:
   ```kotlin
   interface PendingUploadQuery {
       suspend fun findByFileId(fileId: String): PendingUpload?
   }
   ```
   (If `PendingUpload` is currently the entity, you'll either need to expose a domain model or — if entities ARE domain models in this codebase — return the existing type. Verify the existing pattern in `upload/domain/`.)
2. Impl in `upload/data/`: a thin adapter that holds `PendingUploadDao` and delegates. Bind in `UploadModule`.
3. `ConflictRepositoryImpl` and `SyncEventDispatcher` swap their constructor types from `PendingUploadDao` → `PendingUploadQuery`. Drop the cross-feature data import.

Both call sites use only `findByFileId` (verified by the reviewer); no other methods need exposing today.

---

## Round 6 — re-trigger after ADR-020 doc commits (HEAD `6f68a6c`)

The fork claude-review CI ran on the three docs/ADR-020 commits (`72cc896`, `27bf71d`, `6f68a6c`) and surfaced **4 new architectural P1 findings** — all real, all keep. These weren't caught by prior rounds because the surfaces only became scrutinised after EXT-006 (which moved doc-id helpers) and EXT-010 (which introduced the `SafSaveAsBridge` interface split) settled.

| ID | Bucket | Severity | File:Line | Title |
|---|---|---|---|---|
| EXT-017 | architecture | **P1** | `composeApp/src/androidMain/.../externaledit/domain/ExternalEditDocId.kt:41` | Pure-Kotlin helper placed in `androidMain` — invisible to iOS |
| EXT-018 | architecture | **P1** | `composeApp/src/androidMain/.../externaledit/data/SafSaveAsBridge.kt:39` | Data class not `internal` — `MainActivity` injects concrete data type |
| EXT-019 | architecture | **P1** | `composeApp/src/commonMain/.../conflicts/data/database/Migration_9_10.kt:1` | Room migrations placed in feature module; `core:database` must reach into a feature |
| EXT-020 | reliability | **P1** | `composeApp/src/commonMain/.../conflicts/presentation/ConflictResolutionSnackbarRelay.kt:35` | `trySend` result discarded — snackbar can vanish silently |

### EXT-017 — Move `ExternalEditDocId` to `commonMain`

After EXT-006 relocated `composeDocId` / `parseDocId` from data → domain, the file landed at `composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/domain/ExternalEditDocId.kt`. The file has zero Android imports — pure `String`/`Char` operations. Move to `composeApp/src/commonMain/kotlin/com/plcoding/foldio/externaledit/domain/ExternalEditDocId.kt` so any future iOS `ExternalEditor` impl can reuse the same doc-id grammar.

**Fix scope (shared-dev):** package + file move; update imports in `FoldioDocumentsProvider` + `ExternalEditCoordinator` + `AndroidExternalEditor` + tests.

### EXT-018 — `SafSaveAsBridge` not `internal`; MainActivity reaches across layers

`SafSaveAsBridge` (after EXT-005) implements `SaveAsPicker` and is wired in `MainActivity.onCreate` via Koin. The problem: `MainActivity` injects it by the **concrete data type** because `bindLauncher`/`unbindLauncher`/`deliverResult` are NOT on the `SaveAsPicker` interface — they're Activity-lifecycle methods. So Presentation reaches into `data/` directly for a concrete class, violating "Presentation NEVER depends on data directly — only through domain interfaces."

**Fix scope (android-dev):** introduce a second platform interface `ActivitySaveAsBridge` (or similar) in `composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/domain/` exposing only the lifecycle methods. `SafSaveAsBridge` implements both `SaveAsPicker` (for `AndroidExternalEditor`) AND `ActivitySaveAsBridge` (for `MainActivity`). Mark `SafSaveAsBridge` `internal`. Koin binds the same concrete to both interface keys.

### EXT-019 — Room migrations in feature module reverse the dep direction

`MIGRATION_9_10` lives in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/conflicts/data/database/Migration_9_10.kt`. Same for `MIGRATION_10_11`. Both must be referenced from `FoldioDatabase` (in `core/database/`), so `core` ends up importing from a feature — exactly the dependency direction CLAUDE.md prohibits.

**Fix scope (shared-dev):** move both `Migration_9_10.kt` and `Migration_10_11.kt` to `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/database/migrations/` (or wherever `core/database/` puts migrations — verify the existing pattern). Update package declarations + the `addMigrations(...)` references in `FoldioDatabase`/`CoreModule`. Pure relocation; no behavior change.

### EXT-020 — `trySend` result discarded in `ConflictResolutionSnackbarRelay`

`channel.trySend(event)` returns a `ChannelResult<Unit>`. If the channel is closed or the buffer is exhausted, the send silently drops — and a resolution-outcome snackbar (success / error) is the **only** user-visible feedback for conflict resolution. CLAUDE.md cross-cutting: "Surface failures with actionable recovery."

**Fix scope (presentation-dev):** at minimum, attach `.onFailure { logger.warn(...) }` so a missed send is observable. Optional: switch from `trySend` to a suspending `send` if the relay is called from a coroutine context that can suspend (verify the call site).
