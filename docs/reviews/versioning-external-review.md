# File Versioning — Phase 6c External Review Classification

> Source: `claude-review` CI on fork mirror PR `juandgaines/Foldio#23` (HEAD `73d6835`)
> Date: 2026-05-29
> Classifier: team-lead, 4-bucket filter per kmp-feature-pipeline hard rule 10

## Verdict — `ACCEPT — 3 findings to fix-loop`

All three claude-review comments are legitimate technical findings (bugs / architecture). None are nits or "consider…" advisories. None touch test/, .github/, CLAUDE.md, docs/decisions/, docs/deviations/, or .claude/ per hard rule 11.

| # | Bucket | Severity | File:line | One-line |
|---|---|---|---|---|
| EXT-1 | Bug/Correctness | **Blocker** | `FileVersionsScreen.kt:139` | Conditional `rememberModalBottomSheetState()` inside `if (selected != null)` violates Rules of Compose — slot-table desynchronisation on dismissal can crash or silently corrupt state. |
| EXT-2 | Architecture | Should-fix | `FileVersionsViewModel.kt:378` | `versionLabelFor` returns `String "v${n}"` with a hardcoded English `"v"` prefix; presentation layer rule forbids raw strings out of VMs. Must use `UiText.Resource(versions_version_label, ...)`. |
| EXT-3 | Bug/Correctness | Should-fix | `FileVersionsViewModel.kt:132` | VM's `refresh(showSnackbarOnFailure = false)` on subscribe duplicates the repository's `onStart { refreshVersions }` — every screen open fires 2 concurrent `GET /content-items/{fileId}/versions` requests, racing the same `versionDao.replaceFor` write. The underlying issue: repo's onStart silently swallows errors. |

## Recommended fixes

### EXT-1 (Blocker — Compose rules-of-remember)
Hoist `rememberModalBottomSheetState()` out of the `if (selected != null)` guard:

```kotlin
val sheetState = rememberModalBottomSheetState()   // unconditional
val selected = state.selectedVersion
if (selected != null) {
    FoldioVersionActionsSheet(
        ...,
        sheetState = sheetState,
    )
}
```

### EXT-2 (Architecture — UiText for vN label)
1. Add `<string name="versions_version_label">v%1$d</string>` to `strings.xml`.
2. Change `versionLabelFor(...)` to return `UiText.Resource(Res.string.versions_version_label, arrayOf(version.versionNumber))`.
3. Change `VersionRowState.versionLabel` from `String` → `UiText`.
4. Resolve via `.asString()` at the `FoldioVersionRow` call site.
5. Sweep the two inline occurrences in `FileVersionsScreen.kt` (`"v${selected.versionNumber}"`, `"v${nextVersionNumber(...)}"`) to use the same resource.

### EXT-3 (Bug/Correctness — duplicate concurrent refresh)
**Stop-gap fix (this loop):** remove the VM's `refresh(showSnackbarOnFailure = false)` call on subscribe and let the repository's `onStart { refreshVersions }` carry the refresh. The repository should be modified to surface refresh errors through the shared `updateState { … }` mechanism (snackbar) so the gap that motivated the second call is closed.

**Architectural follow-up (not this loop):** define a clean error surface on `VersionRepository.observeVersions` (e.g., emit a `Result<List<Version>>` or expose a sibling `refreshState: StateFlow<Result<…>>`) so VMs never need to fire a parallel refresh. Track as a deviation if not done in this loop.

## Dispatch decision

Send all three to `presentation-dev` as a single Phase 6d fix-loop. EXT-1 + EXT-2 are pure presentation changes. EXT-3 has a presentation half (remove the duplicate call) and a data half (surface refresh errors) — but the stop-gap is presentation-only, so shared-dev can be left out of this loop and the architectural follow-up tracked separately.

## Hold-for-owner items

None — all three findings are clear, technical, and within agent-modifiable scope.
