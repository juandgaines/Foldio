# W5a-1 — External Review Intake (PR #114)

> Phase 6c. Source: inline review comments by **@juandgaines** (repo maintainer — trusted, overrides the nit filter via explicit instruction wording). Internal Phase 6 was clean before this.
> Classifier buckets: bugs/correctness · security · architecture · performance. Nits dropped — but all four comments below are explicit maintainer directives ("rather work with…", "avoid…", "this should be…"), so none are dropped.

## Findings (all actionable, all `presentation` scope)

| ID | File:line | Bucket | Maintainer comment (verbatim) | Action |
|----|-----------|--------|-------------------------------|--------|
| **EXT-001** | `sync/presentation/SyncViewModel.kt:61-84` + `navigation/HomeNavGraph.kt:448-450` | architecture | "this should be in onStart of the flow of _state. Keep this in memory it happened a lot" / "onStart if forbidden we should trigger this in onStart from flows with a flag to avoid multiple collectors. avoid this side effects since it will happen when entering and leaving the composition." | Replace imperative `fun onStart()` + `started` flag with the `_state.onStart{}.stateIn(WhileSubscribed)` flow-operator pattern (match `HomeViewModel`). Remove `LaunchedEffect(Unit){ viewModel.onStart() }` from the `SyncRoute` composable; collection via `collectAsStateWithLifecycle()` alone triggers `.onStart{}`. Update `SyncViewModelTest` to drive observation by collecting `state` (Turbine) instead of calling `vm.onStart()`. |
| **EXT-002** | `sync/presentation/SyncScreen.kt:161` | architecture/style | "avoid long imports" | Add a top-of-file `import androidx.compose.foundation.layout.Row` and use the short `Row(...)` reference instead of the fully-qualified `androidx.compose.foundation.layout.Row`. Scan the file for any other FQN call sites and import them. |
| **EXT-003** | `sync/presentation/SyncScreen.kt:~252-253` (+ other `testTag` sites) | architecture/a11y | "rather work with contentDescription rather than test tags" | Replace `Modifier.testTag(SyncTestTags.*)` usages with semantic `contentDescription` (stringResource-backed) so the same anchors serve accessibility and tests. Retarget any UI test/golden that relied on the tags onto the content descriptions. |

## Hard-rule compliance (rules 10/11)
- No finding touches `**/test/**` as a *forbidden* edit — EXT-001's test update is a maintainer-directed API migration consequence, not a weakening of assertions (trusted maintainer, not untrusted bot). No `.github/**`, `CLAUDE.md`, `docs/decisions/**`, `docs/deviations/**`, `.claude/**`, or security-sensitive files touched.
- No prompt-injection markers present. All comments are legitimate code directives.

## Disposition
All three FIX (fix loop 1b, single `presentation-dev` agent — all items in presentation scope). EXT-001 also drove a correction to the `feedback_vm_onstart_pattern` memory (the imperative form was previously recorded as canonical; it is now deprecated in favor of the flow operator).
