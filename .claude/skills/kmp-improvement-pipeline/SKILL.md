---
name: kmp-improvement-pipeline
description: Orchestrate the 8-agent team for changes to the already-shipped app — bug fixes, design-system migrations, and feature upgrades. Sibling pipeline to kmp-feature-pipeline; same agents, same team/git/scope plumbing, but three track-specific flows instead of one. Use whenever the user asks to "fix bug X", "apply the light theme to code", "upgrade feature Y", "resolve DEV-NNN", "hotfix the prod issue", or any similar request that operates on an existing codebase rather than shipping a net-new feature.
---

# KMP Improvement Pipeline

The canonical flow for improving an already-shipped app via the 8-agent team. Same agents as `kmp-feature-pipeline` (spec-analyzer, designer, 4 dev agents, code-reviewer, acceptance-verifier), but routed through **three tracks** — Bugfix, Design System Migration, Feature Upgrade — each with a track-specific Phase 1 (triage / audit / delta) and Phase 7 (acceptance shape).

> **Foldio note:** Post-replan (2026-05-07), retrofits of already-shipped waves are labeled **R1–R5** (R3 = Files API path migration, R4 = SSE retrofit, R5 = upload E2E). These route through this pipeline (Feature Upgrade track). New-work units **W5'** and **W6** route through `kmp-feature-pipeline` instead. See `docs/implementation-plan/replan-2026-05-07.md`.

## When to load this skill

| Trigger phrase | Track |
|---|---|
| "fix bug", "broken", "crashes when", "reported issue", "regression", "doesn't work" | **Bugfix** |
| "P0", "hotfix", "emergency", "prod is down", "security fix", "CVE" | **Bugfix → Hotfix sub-variant** |
| "apply the light theme", "migrate DS", "design system update", "apply Figma changes", "roll out new tokens" | **DS Migration** |
| "add X to existing feature Y", "upgrade Y", "extend Y", "add capability to working feature" | **Upgrade** |
| "resolve DEV-NNN" | **Bugfix** if severity ≤ Low, else **Upgrade** — cross-reference `docs/deviations/` first |
| "develop feature X" / "start wave N" / "implement Y from scratch" | ❌ — load `kmp-feature-pipeline` instead |
| "fix this typo" / "bump a version" / "tweak this log level" | ❌ — just do it, no pipeline |

**Rule of thumb:** use this skill when the work operates on code that already exists and ships to users. Use `kmp-feature-pipeline` when the work is a net-new feature against a spec that hasn't been built yet.

**Ambiguous phrase → ask one clarifying question** before declaring the track. Mis-routing costs a phase cycle. Compound requests ("fix the login bug AND add a password toggle") → split into two sequential runs, never interleave — the acceptance criteria formats are incompatible.

## The 7 phases (shared across tracks)

```
0. BRANCH      you                                 → feature/<slug> or hotfix/<slug>
1. PLAN        spec-analyzer OR designer           → triage / audit / delta (track-specific)
2. DESIGN      designer (optional)                 → skipped in most bugfixes and all DSM
2.5 SLICE      you (+ spec-analyzer)               → slice manifest + pre-created stacked branches
               (Upgrade/large DSM only)              (target ≤400 LOC/slice, hard max 500; Bugfix/Hotfix skip)
3. CODE        one or more dev agents              → PER SLICE when sliced: checkout branch, then
                                                     surgical fix / DS apply / additive upgrade
4. BUILD       you                                 → gradle verifies compile + scripts/pr-size-check.sh
                                                     (BLOCKS the slice PR if >500 LOC) → open slice PR
5. TEST        dev agent(s)                        → regression test (mandatory in Bugfix)
6. REVIEW      code-reviewer [+ designer]          → track determines designer peer requirement
6b. FIX LOOP 1                                     → back to dev if internal findings (skipped in Hotfix)
6c. EXT REVIEW external-review intake              → solo (optional — skipped if no PR; skipped in Hotfix
                                                     entirely). WAIT for the server review signal, then
                                                     fetch/classify — same wait gate as the feature pipeline (rule 9)
6d. FIX LOOP 1b                                    → back to dev if external critical findings
7. ACCEPTANCE  acceptance-verifier                 → track-specific acceptance shape
7b. FIX LOOP 2                                     → back to dev if gaps
```

**How the tracks differ:**

| Phase | Bugfix | DS Migration | Upgrade |
|---|---|---|---|
| 1 | `spec-analyzer` → triage report | `designer` → code-delta inventory | `spec-analyzer` → additive delta + regression risk list |
| 2 | skipped (unless visual bug) | **skipped** — Figma work IS the input | optional (only if UI surface changes) |
| 3 | ONE dev agent solo (no team) | `presentation-dev` solo (+ `android-dev` rarely) | full team via `TeamCreate` |
| 5 | same agent, mandatory regression test | `presentation-dev`, often zero new tests | both dev test agents via `TeamCreate` |
| 6 | `code-reviewer` solo (+ `designer` only if Phase 2 ran) | `code-reviewer` + `designer` via `TeamCreate` | `code-reviewer` + `designer` (backend-only drops designer) |
| 7 | "BUG CLOSED" — repro fixed + no AC regression | "APPLIED" — delta items applied + pixel delta ≤ threshold | "UPGRADED" — new ACs PASS + existing ACs preserved |

**Phase 2.5 (SLICE) per track:** **Upgrade** always slices — a feature upgrade that crosses layers is
exactly the case that produced 10K-line PRs, so author a slice manifest before code (see
`kmp-feature-pipeline/SKILL.md` "Phase 2.5 SLICE" + `git-flow.md` §6). **Bugfix / Hotfix** are
single-slice by nature (one surgical fix + its regression test = one ≤400-LOC PR — skip 2.5 entirely).
**DS Migration** slices by component group only when the delta is large (e.g. a 47-component re-theme →
one stacked PR per group of related atoms); a small DSM is one PR. Whichever track, Phase 4 still runs
`scripts/pr-size-check.sh` (≤400 PASS / ≤500 WARN / >500 BLOCK).

See `tracks.md` for the full per-track breakdown with phase inputs, outputs, and compression rules.

## Routing (what to load when)

Load only what you need for the phase you're in:

| What you need | File |
|---|---|
| Canonical phase flow per track (agent composition, idle rules, artifact paths) | `tracks.md` |
| Bug-report parsing template, severity taxonomy (P0/P1/P2/P3), regression-vs-intended decision tree | `triage-protocol.md` |
| How to close a `DEV-NNN` entry during an improvement run + post-merge edit to the deviations doc | `deviation-resolution.md` |
| Copy-pasteable `Agent` / `TeamCreate` / `SendMessage` templates per (track × phase) | `examples/phase-dispatches.md` |
| Per-track fix-loop behavior — Hotfix skips fix-loop-1, DSM requires designer peer, Upgrade regression semantics | `examples/fix-loops.md` |
| Manual device-test protocol for strict-scope PRs (Bugfix on crypto/Worker/upload/etc.) — load BEFORE `gh pr create` | `kmp-pr-manual-test-protocol` (sibling skill) |

**Shared with `kmp-feature-pipeline` — load from there, never duplicate:**

| What you need | Load from |
|---|---|
| `TeamCreate` + `SendMessage` + shutdown protocol + idle-teammate handling | `kmp-feature-pipeline/team-protocol.md` |
| Agent scope table (scope boundaries are identical for improvement work) | `kmp-feature-pipeline/scope-boundaries.md` |
| Git worktree strategy, commit discipline, Wave-1 incident retro | `kmp-feature-pipeline/git-flow.md` |
| Universal git + Conventional Commits rules | `git-commit-flow` skill |

These three reference files from the sibling skill are unchanged for improvement work. The agents, the boundaries, the commit discipline — all identical. The only delta is how the *phases* wrap them, which is what `tracks.md` + `examples/*` in this skill document.

**Always load `scope-boundaries.md` and `team-protocol.md` before any multi-agent phase.** The Wave-1 `FoldioColors.kt` collision (a Phase 3 dispatch without `TeamCreate`) is the reason both files exist.

## Hard rules

**Rules 0, 2, 3, 4, 5, 7, 8, 9, 10, 11 from `kmp-feature-pipeline/SKILL.md` carry over unchanged.** Read them there. **Feature-pipeline Rule 15 (≤400 production LOC target / 500 hard max per stacked PR, enforced by `scripts/pr-size-check.sh`) also carries over** — distinct from this skill's own rule 13 (Hotfix) below; when in doubt, "the slice-budget rule" means the feature-pipeline one. Rules 9–11 (Phase 6c external review intake, the 4-bucket classifier, the hard deny-list + prompt-injection defense) apply identically to improvement runs whenever a PR is open — with one delta documented under the new rule 14 below.

**Rule 1 (amended for improvements):** `TeamCreate` is required only when spawning **2+ agents in one phase**. Bugfixes and DS migrations are frequently single-agent (one dev fixing a bug; `presentation-dev` solo applying a DS delta) — skip `TeamCreate` entirely in those cases, dispatch the agent directly. `TeamCreate` is still mandatory for Phase 3 of Upgrade track and Phase 6 of DSM track (always 2+ agents).

**Rule 6 (amended for improvements):** `designer` is a mandatory Phase 6 peer for DS Migration and Upgrade-with-UI. For pure-backend Upgrade and for non-visual Bugfix, `code-reviewer` runs solo in Phase 6.

**New rules specific to improvement work:**

9. **Deviations are resolved, not created.** An improvement run MUST NOT introduce a new `DEV-NNN` entry unless the user explicitly approves a new deferral. Every finding either gets fixed, rejected as false positive, or escalated to the user. Diff `docs/deviations/` before Phase 3 and again before Phase 7. See `deviation-resolution.md`.
10. **Regression tests are mandatory in Bugfix track.** The fix lands with a test that fails without the fix and passes with it. Write the test first, verify it fails, apply the fix, verify it passes. No bug is "closed" until a regression test pins the behavior. This is how we keep Wave-1's FAIL findings from coming back in Wave N+1.
11. **Existing tests are a locked baseline.** No improvement run may modify or delete a passing test to make the suite green. If a test fails after an improvement, the improvement broke something — fix the code, not the test. Tests only change when the contract they test intentionally changes (Upgrade track, documented in the Phase 1 delta doc).
12. **Track is declared explicitly at Phase 0.** The team lead states the track (Bugfix / Hotfix / DS Migration / Upgrade) in the same message that creates the branch. Changing tracks mid-pipeline is forbidden — abort and restart. Silent track drift corrupts the acceptance-criteria format.
13. **Hotfix sub-variant has no Phase 2, no designer-peer in Phase 6, and no fix-loop-1.** See `examples/fix-loops.md`. The "hotfix" label must be justified by actual P0 severity — never use it as a shortcut for regular bugs.
14. **Hotfix sub-variant also skips Phase 6c and 6d entirely.** A P0/security hotfix ships under time pressure; waiting for external reviewers (GitHub Copilot + humans) before merging defeats the compression the Hotfix variant exists for. Any external review comments that arrive AFTER the hotfix merge become follow-up bugfix tickets, not fix-loop-1b triggers. Bugfix (standard), DSM, and Upgrade all run Phase 6c normally when a PR is open.

15. **PR creation MUST run `kmp-pr-manual-test-protocol` for strict-scope improvement PRs.** Same shape as `kmp-feature-pipeline` rule 13 — before `gh pr create` (or `gh pr edit` to finalize the body), apply that skill's strict-scope criteria. Bugfix track is the most frequent trigger (a fix touching crypto / Worker / upload / download / on-disk state by definition needs device verification). DSM and pure-UI Upgrade tracks usually skip (designer audit + screenshot gates suffice). **Hotfix track skips the protocol entirely** — same logic as rule 14: P0 ships under time pressure; the post-merge follow-up bugfix carries the protocol if needed.

16. **Strict-scope merge gate (when rule 15 applies).** Do NOT `gh pr merge` until the maintainer explicitly confirms ("all tests checked", "device verified, merge it") — Phase 6c + Phase 7 + external CI green are necessary but not sufficient. Per memory `feedback_pipeline_verdict_is_not_merge_authorization`. Hotfix track is exempt (rule 13).

## Common mistakes (learned the hard way)

| Mistake | Why it hurts |
|---|---|
| Running the full 7 phases for a 1-file typo fix | The pipeline's overhead exceeds the fix. If it's 20 lines or fewer in one file, just do it. |
| Spawning `TeamCreate` for a single-agent bugfix | Ceremony with no benefit. Rule 1 is amended — skip `TeamCreate` when you're only dispatching one agent. |
| Declaring "hotfix" for a non-P0 bug to skip Phase 2 | The Hotfix sub-variant's compression exists for real emergencies. Mis-applying it skips review ceremony a real bug deserves. |
| Running DS Migration through Phase 2 (re-designing in Figma) | Phase 2 is skipped in DSM because the Figma work IS the input to this pipeline. Re-running design during migration is how designs drift. |
| Letting `shared-dev` participate in a pure DS Migration | `shared-dev` is idle for DS migrations (rule: follow the delta doc). Spawning it creates cross-layer edits the migration doesn't need and invites collisions on `FoldioColors.kt`. |
| Modifying an existing test to make it pass | Rule 11. If the test fails after your improvement, you broke something. Fix the code. |
| Adding a new `DEV-NNN` entry during an improvement run | Rule 9. Improvements resolve deviations; they don't create new ones without explicit user approval. |

## Pipeline compression (when to skip phases)

Improvement work compresses more aggressively than feature work. Always **state the compression explicitly** when dispatching — silent compression hides drift.

| Situation | Compression |
|---|---|
| **Hotfix (P0/security)** | Skip Phase 2. Phase 6 degraded to PASS/BLOCK smoke-check (code-reviewer only, WARN/NOTE become follow-up tickets). Skip fix-loop-1. Phase 4 + 5 still mandatory. |
| **Trivial bugfix (1 file, <20 lines, non-UI)** | Consider skipping the pipeline entirely. If in doubt, run it — the overhead is small. |
| **DS migration with an existing design cache (e.g., light-theme)** | Phase 1 is faster (cache exists). Phase 2 skipped. Phase 3 single-agent. Phase 5 usually zero new tests. Phase 6 NOT compressed (designer peer mandatory). |
| **Backend-only upgrade** | Phase 2 skipped. Phase 6 `designer` skipped. Phase 3 `shared-dev` solo unless platform actuals are touched. |
| **UI-only upgrade** | Phase 3 drops `shared-dev`. Reference: ADR-002 "Pure UI refactor" rule. |
| **Deviation resolution that unblocks a trivial change** | Phase 1 can be one page — the deferral doc already holds most of the delta. |

**What never compresses:** Phase 0 (branch), Phase 4 (build + `pr-size-check.sh` budget gate), Phase 7 (acceptance), hard rule 9 (no new deviations), hard rule 10 (Bugfix regression test). These are invariants across all tracks — even a Hotfix PR must pass the size gate (a P0 fix that needs 500+ LOC is not a hotfix).

## Related skills

- `kmp-feature-pipeline` — **sibling pipeline** for net-new features. Use that when the unit of work is greenfield against a spec; use this when the unit of work operates on code that already ships. The two cross-link intentionally; `scope-boundaries.md`, `team-protocol.md`, and `git-flow.md` live in the feature pipeline and are shared by both.
- `git-commit-flow` — universal commit discipline (branch-first, Conventional Commits, atomic splitting, merge strategies). Load before every improvement run — the pipeline's git rules build on this base.
- `cross-reference-audit` — run before starting a large Upgrade track to catch any drift between specs, the plan, and agent configs before you commit to the phase flow.
- `kmp-architecture` — rules `code-reviewer` checks against; identical for improvement work.
