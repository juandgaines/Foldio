# Phase 6d Verification — File Versioning EXT Fix-Loop

**Verdict: PASS — fixes correctly address EXT-1/EXT-2/EXT-3 with no regression**

Commits reviewed:
- `dae235f` — EXT-1: hoist `rememberModalBottomSheetState` for slot-table safety
- `7e6fa31` — EXT-2: replace hardcoded `vN` label with `UiText.Resource`
- `da67502` — EXT-3: remove duplicate refresh on subscribe

---

## Audit Table

| Finding | Verdict | Evidence |
|---|---|---|
| EXT-1: `rememberModalBottomSheetState()` unconditional | PASS | `FileVersionsScreen.kt:139` — called before `if (selected != null)` at line 141 in `FileVersionsScreen` composable body |
| EXT-1: no other conditional `remember*` in `FileVersionsScreen.kt` | PASS | Full sweep: `snackbarHostState` (line 84, root composable, unconditional); `sheetState` (line 139, screen composable, unconditional); `menuOpen` (line 197, `FileVersionsTopBar` composable, unconditional) |
| EXT-1: `FoldioVersionActionsSheet.sheetState` receives hoisted value | PASS | `FileVersionsScreen.kt:172` — `sheetState = sheetState` passed at call-site; `FoldioVersionActionsSheet` signature has no default for `sheetState` |
| EXT-2: `VersionRowState.versionLabel` type is `UiText` | PASS | `FileVersionsState.kt:79` — `val versionLabel: UiText` |
| EXT-2: `versionLabelFor` returns `UiText.Resource` | PASS | `FileVersionsViewModel.kt:416-419` — `UiText.Resource(id = Res.string.versions_label, args = arrayOf(version.versionNumber))` |
| EXT-2: no hardcoded `"v"` prefix in ViewModel or State | PASS | Grep found only comment references (KDoc lines 77, 410) — no production string literals |
| EXT-2: `FoldioVersionRow` call-site uses `.asString()` | PASS | `FileVersionsScreen.kt:320` — `versionLabel = row.versionLabel.asString()` |
| EXT-2: no inline `"v${...}"` in `FileVersionsScreen.kt` | PASS | Grep clean; `versions_label` resource used via `stringResource(...)` at lines 146-149 |
| EXT-2: snackbar labels using version label use `asStringAsync()` | PASS | `FileVersionsViewModel.kt:227` (pin), 284 (restore), 324 (delete) — all call `versionLabelFor(version).asStringAsync()` before composing into `UiText.Resource` args |
| EXT-3: no `refresh(showSnackbarOnFailure = false)` on subscribe | PASS | `observeVersions()` at lines 116-149 — only `.onEach { }` + `.launchIn(viewModelScope)`; no priming `refresh()` call |
| EXT-3: `refresh(...)` method preserved for user-initiated retry | PASS | `FileVersionsViewModel.kt:159-180` — method intact; wired via `FileVersionsAction.Refresh` |
| EXT-3: rationale comment present | PASS | `FileVersionsViewModel.kt:130-148` — full comment explains EXT-3 decision and links to deviation doc |
| EXT-3: deviation doc exists | PASS | `docs/deviations/DEV-versioning-EXT-3-repo-refresh-error-swallow.md` — covers trade-off, stop-gap, reconciliation shape |

---

## Regression Sweep (`e5fb4fa..HEAD` diff scope)

| Check | Result | Notes |
|---|---|---|
| New hardcoded English strings in production code | PASS | Grep for `"[A-Z][a-z]+ [a-z]"` returns no matches in `presentation/` files |
| `withContext(io)` wrapping on Ktor/Room calls | PASS | No `withContext` in presentation or data layers; data layer comments at `VersionRepositoryImpl.kt:53` and `VersionsApiService.kt:30` explicitly document main-safety |
| `CancellationException` swallowed | PASS | `VersionRepositoryImpl.kt:154` — `if (it is CancellationException) throw it` correctly rethrows |
| All Compose `remember*` calls unconditional | PASS | Three call-sites verified above; none conditional |
| DS atoms stateless | PASS | `FoldioVersionActionsSheet` has no `remember*` in body; `sheetState` is required param with no default. Pre-existing `FoldioBottomSheet.kt:47` default-param issue is not introduced by these commits and not touched in this diff |
| Tests compile (structural check) | PASS | `FakeVersionRepository` implements all `VersionRepository` methods; `FakeNetworkObserver` reused from auth test infrastructure; no API shape changes |
| `LaunchedEffect` keys correct | PASS | `LaunchedEffect(rows.size)` at `FileVersionsScreen.kt:339` is an intentional no-op placeholder (empty body, comment explains intent); not a side-effect violation |
| `UiText.asStringAsync()` is callable as suspend | PASS | `UiText.kt:28-36` — `suspend fun asStringAsync()` confirmed; called inside `ObserveAsEvents` suspend lambda (`ObserveAsEvents.kt:17`) |

---

## Pre-existing Issues (not introduced by these commits, not blocking)

| Location | Issue | Classification |
|---|---|---|
| `FoldioBottomSheet.kt:47` | `sheetState: SheetState = rememberModalBottomSheetState()` default parameter — caller that omits the arg will trigger `remember*` at call-site, violating DS statelessness rule. Noted in Wave 2 checklist. | Pre-existing / Wave 2 known gap |

No new findings. The three EXT commits are clean.
