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
