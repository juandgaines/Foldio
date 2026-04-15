# Wave 2 — Agent Retrospective

Post-mortem of agent/skill gaps discovered during the Wave 2 File Management delivery. The app shipped to human review with a double bottom bar, double status-bar padding, and other bugs that the pipeline should have caught before delivery. This document records what each agent failed to apply and the reinforcement we added.

## Findings by agent

### `presentation-dev` — 4 rule violations, all now codified as non-negotiables

| # | Skill / rule | What was missed | Fix shipped |
|---|---|---|---|
| 1 | `kmp-design-system` | `FoldioBottomSheet` held `rememberModalBottomSheetState()` internally | Agent now has an explicit "DS components are stateless" non-negotiable with ✅/❌ code examples. Code-reviewer checklist gained a DS-stateless check (§9). |
| 2 | `kmp-navigation` | `MovePickerViewModel` used `savedStateHandle.get<String>("itemId") ?: ""`. My first fix attempt was also wrong (it moved to `savedStateHandle.toRoute<T>()` inside the ViewModel, which leaks navigation into the presentation layer). | Correct pattern: route extracted at the composable layer via `backStackEntry.toRoute<T>()`, primitive fields passed into ViewModel via Koin `parametersOf(...)`. Matches existing `AuthNavGraph.kt:98-102` / `ResetPasswordViewModel` pattern. Agent rule and code-reviewer §11 rewritten accordingly. |
| 3 | Compose basics | `onAction(LoadMore)` called directly in LazyColumn item body (3 sites) | Agent gained an explicit "no side effects in composition" non-negotiable. Code-reviewer §9 now calls out this specific pattern with the Wave 2 reference. |
| 4 | Scaffold architecture | Screens each added their own `bottomBar` + `TopAppBar` competing with root `Scaffold` → double bar + double status-bar padding | ADR-003 created (`docs/decisions/003-root-column-not-nested-scaffolds.md`). Agent gained a "Scaffold / inset architecture" section. Code-reviewer added §10 with a CRITICAL severity rule for nested scaffolds. `kmp-compose-screenshot` added to the agent's skills list. |

### `shared-dev` — 2 rule violations

| # | Skill / rule | What was missed | Fix shipped |
|---|---|---|---|
| 1 | `kmp-file-sync` | Repository was API-first with cache-fallback; ViewModels never called `getCachedItems()`. Cold start offline showed error state, not cached content. | Agent gained a "cache-first, not cache-fallback" non-negotiable with a Flow-based example. Code-reviewer §6 Reliability added a check that `getCached*` methods must have at least one caller. |
| 2 | `kmp-data-encryption` | `DatabaseFactory` on both platforms uses plain `Room.databaseBuilder`. CLAUDE.md §Security requires at-rest encryption. | Agent gained a "Database encryption is mandatory" non-negotiable. Code-reviewer §5 Security now explicitly requires SQLCipher or column-level encryption for DAOs storing user data — "Plain `Room.databaseBuilder(...)` is a FAIL." |

### `designer` — Mode B audit effectively skipped for Wave 2

| # | Gap | Fix shipped |
|---|---|---|
| 1 | Phase 6 audit did not fetch Figma screenshots and did not compare against running app. Design cache alone was used as verification. Double-scaffold bug shipped to human review. | Agent Mode B rewritten. Now explicitly a **blocking gate** in the pipeline: MUST fetch fresh Figma screenshots via `get_screenshot`, MUST request emulator screenshots, MUST STOP and report a blocker if either is unavailable. CRITICAL visual findings (double scaffolds, stacked bars, wrong padding) bypass spec-analyzer filtering and block merge. Mirrors pipeline skill rule #12. |

### `code-reviewer` — 4 missing checks, now added

1. **§5 Security** — explicit DB encryption enforcement with "plain `databaseBuilder` is a FAIL" verdict
2. **§6 Reliability** — cache-first loading check (repositories with `getCached*` must have callers); `ShowError` event wiring check (dropped events are a FAIL)
3. **§9 Compose Best Practices** — DS-stateless rule called out; side-effects-in-composition rule expanded with the Wave 2 pattern
4. **§10 NEW — Scaffold / inset architecture** — no nested Scaffolds, no `windowInsets = WindowInsets(0)`, no screen-level `bottomBar` parameter
5. **§11 NEW — Navigation typed routes** — `savedStateHandle.toRoute<T>()` required, string-key lookup is a FAIL

### Pipeline orchestration (me, this session) — 4 process gaps

These are not agent gaps — they're how I ran the pipeline. Captured as feedback memories so future sessions don't repeat them.

1. Skipped Phase 5 TEST entirely
2. Ran Phase 7 acceptance before Phase 6c external review (pipeline order is REVIEW → EXTERNAL → ACCEPTANCE)
3. No commits, no PR, no stacked PRs despite the `feedback_stacked_prs` memory saying max ~400 lines per PR for human reviewability
4. Did not apply `kmp-compose-screenshot` skill — a screenshot test on the home screen would have caught the double bottom bar in CI before anyone eyeballed it

## What did NOT need fixing

- `spec-analyzer` — produced AC-002 checklist correctly, output format matched the agent definition. No changes needed.
- `acceptance-verifier` — ran correctly, found 14 FAILs with specific file/line evidence. Only issue was orchestration order (run before external review), which is a pipeline gap not an agent gap.
- `kmp-architecture` skill content — the rules are fine; the gap was agents not applying them, not the rules themselves.

## How we verify this doesn't recur

1. Next feature: the `designer` agent MUST report screenshot comparison or block. If it tries to pass the audit without screenshots, the orchestrator should reject and re-dispatch.
2. Next feature: `shared-dev` must explicitly report in its handoff summary whether `kmp-data-encryption` was applied and whether every `getCached*` method has a caller.
3. Next feature: `presentation-dev` must either run the `kmp-compose-screenshot` skill or explicitly declare "visual verification pending designer audit" in its handoff.
4. `code-reviewer` checklist now has the specific patterns that slipped through, so future reviews flag them.

## References

- ADR-003: `docs/decisions/003-root-column-not-nested-scaffolds.md`
- Pipeline rule #12: `.claude/skills/kmp-feature-pipeline/SKILL.md`
- Code review: `docs/reviews/wave-2-code-review.md`
- Acceptance verification: `docs/reviews/wave-2-acceptance-verification.md`
- Visual audit: `docs/reviews/wave-2-visual-audit.md`
