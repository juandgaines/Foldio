# ADR-027: Slice-first stacked pipeline — decide the PR stack before writing code

**Status:** Accepted.
**Date:** 2026-06-08.
**Related:** [ADR-012](./012-stacked-pr-workflow.md) (stacked-PR cascade + Room-migration-collision recipe — **preserved**; this ADR supersedes only its *post-code* split timing), [ADR-002](./002-agent-team-pipeline.md) (the 8-agent pipeline this amends); skills `kmp-feature-pipeline`, `kmp-improvement-pipeline`, `git-commit-flow`; memory `feedback_stacked_prs` (~400-LOC cap), `feedback_worktree_from_main`, `feedback_agent_worktree_isolation_not_reliable`.

## Context

The pipeline is supposed to ship small, reviewable, stacked PRs (~400 production LOC each — `feedback_stacked_prs`). In practice it kept producing 10K-line monoliths. The discipline already existed; it was applied at the wrong time. The failure was one line in `kmp-feature-pipeline/git-flow.md` §6:

> **Phase 3 (CODE):** agents write code. **The team lead splits the output into stacked branches/PRs.**

The split was **post-code**. Phase 3 spawned 4 dev agents into one shared working tree on one branch; they wrote the entire feature; *then* the team lead was expected to carve the accumulated diff into compilable, stacked, ≤400-LOC slices. That retro-carve is archaeology — reconstructing topological order and compile-clean seams from a finished 10K-line diff — so it was skipped on essentially every run, and the monolith merged. Three things reinforced the failure:

- The 400-LOC rule lived in §6 of a reference file loaded *after* Phase 3, not in the Hard Rules.
- Phases 5/6 explicitly operated on "the full stack / full codebase," so nothing in the flow ever thought in slices.
- Nothing mechanical refused an oversized PR; compliance was pure team-lead initiative under time pressure.

A measurement made the scale concrete: `scripts/pr-size-check.sh main~6...main` reports **9,523 production LOC** across six recent merges — the exact "10K PR" the user was tired of.

A second constraint shaped the fix. The obvious "give each slice its own isolated branch" via `isolation:worktree` does **not** work: worktree agents branch from `main`, not from a parent branch (`feedback_worktree_from_main`), so an auto-worktree cannot produce a branch *stacked* on the previous slice — and in practice the isolation often doesn't even fire (`feedback_agent_worktree_isolation_not_reliable`).

## Decision

**Move the stack decision from after-code to before-code, and enforce the per-PR budget with a machine.** A pipeline run still takes a whole unit of work and emits a *stack* of small PRs — but it authors the stack first.

1. **New Phase 2.5 (SLICE), before Phase 3.** The team lead (optionally with `spec-analyzer`) carves the unit of work into N slices and writes a manifest at `docs/slice-manifests/<unit>.md` (template: `docs/templates/slice-manifest.md`). Slicing is **hybrid / budget-driven**: layer seams (domain→data→UI→DI) for infrastructure, behavior seams (read→write→polish) for features; the seam is judgment, **≤400 production LOC per slice is the target and 500 the hard ceiling**. The manifest is validated before any code: every acceptance criterion maps to exactly one slice, each slice compiles standalone (no forward reference to a later slice), and `depends-on` forms a valid linear stack.

2. **Branch-per-slice, pre-created, direct-to-tree dispatch.** After the manifest is approved, pre-create all slice branches as empty refs in dependency order (`git branch feat/x-s2 feat/x-s1`, …). Phase 3 then runs **once per slice, in order**: `git checkout` the slice branch, dispatch the slice's dev team via `TeamCreate` **into the shared working tree** (the §1 default — *not* `isolation:worktree`), so the team's commits land on that slice's branch. No 10K-line diff is ever assembled in one tree, so there is nothing to carve. `isolation:worktree` stays the §1 escalation case (untrusted mass refactor / parallel exploration) and only for slices based on `main`.

3. **Three-tier size gate at Phase 4.** `scripts/pr-size-check.sh <base>...<slice-branch>` counts added lines in production source (`.kt/.kts/.java/.swift`), excluding tests, generated code (`build/`, `schemas/`, `*.api`), docs, and binaries. **≤400 → PASS; 401–500 → WARN (allowed, flagged); >500 → BLOCKED (exit 1).** The 100-line tolerance band keeps the gate from forcing an artificial split when a slice lands slightly over the target, while the hard 500 ceiling still makes a monolith impossible. A blocked slice is **re-sliced, not waved through**. This is new Hard Rule **#15** in `kmp-feature-pipeline/SKILL.md` (#13/#14 there are the `kmp-pr-manual-test-protocol` rules); it carries over to `kmp-improvement-pipeline` (distinct from that skill's own rule-13 = Hotfix) and is a never-compresses invariant on every track, Hotfix included.

4. **Per-track application (improvement pipeline).** *Upgrade* always slices (cross-layer upgrades are exactly the 10K-PR case). *Bugfix / Hotfix* are single-slice by nature — one surgical fix + its regression test = one ≤400-LOC PR — so they skip Phase 2.5 but still pass the size gate. *DS Migration* slices by component group only when the delta is large.

**Merge / propagation is unchanged — ADR-012 still governs it.** Bottom-up squash-merge, the `git rebase --onto` cascade after each merge, the "retarget upper PR's base before `--delete-branch`" ordering, and the Room-migration-collision version-bump recipe all remain in force. This ADR changes *when the stack is created* (Phase 2.5, before code), not *how it is merged* (ADR-012, after review).

## Consequences

**Positive**
- A run produces a stack of ~400-LOC PRs by construction; the 10K-line monolith is structurally impossible because no single branch ever accumulates the whole feature, and the 500 hard ceiling blocks any slice that tries.
- Human review is per-slice and reviewable in one sitting — the original intent of `feedback_stacked_prs`.
- The split is mechanical (pre-authored manifest) instead of archaeological (post-hoc carve), so it actually gets done.
- The gate is a machine, not discipline; an oversized PR cannot be opened by accident.
- The 400/500 tolerance band avoids churning a perfectly good slice that lands at 430 LOC into two awkward PRs.
- Sidesteps the unreliable-worktree problem by using direct-to-tree dispatch on pre-created branches.

**Negative / cost**
- Phase 3 is more sequential: stacked slices run in dependency order rather than four agents at once on one feature. Mitigation: sibling slices that share a base and touch non-overlapping files may run concurrently; parallelism still exists *within* a slice across layers.
- Phase 2.5 adds up-front planning effort per unit of work. This is the point — it front-loads the decomposition that was previously deferred (and then skipped).
- Slice mis-estimation can still trip the gate mid-run; the recovery is to re-slice that manifest row, which is cheap because the branches above it are pre-defined.

## Alternatives considered

- **Keep post-code split, add a checklist reminder.** Rejected — the split being skipped was never a memory problem; it was that carving a finished 10K diff is genuinely hard. A reminder doesn't make the hard thing easy.
- **One pipeline run = one PR (re-run PLAN/DESIGN per slice).** Rejected per the user — wasteful (re-planning per slice) and unnecessary; a single run can emit the whole stack.
- **Hard 400 with no tolerance.** Rejected — too brittle; it would force splitting a 410-LOC slice into a 250 + 160 pair purely to satisfy the number, adding cascade overhead for no review benefit. The 400-target / 500-ceiling band keeps the intent without the brittleness.
- **Stacked-PR tooling (Graphite / ghstack / jj).** Rejected for the same reasons as ADR-012 — the explicit `git rebase --onto` cascade is transparent and adds no dependency for a single-author project.
- **`isolation:worktree` per slice.** Rejected — worktrees branch from `main` (can't stack) and the isolation is unreliable in practice.
