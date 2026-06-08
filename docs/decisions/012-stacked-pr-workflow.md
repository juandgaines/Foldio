# ADR-012: Stacked-PR workflow with surgical commit split

**Status:** Accepted (established 2026-05-19 from W6/W7/R5.1 stack). Split *timing* superseded by [ADR-027](./027-slice-first-stacked-pipeline.md) — the stack is now authored at Phase 2.5 **before** code, not carved from a finished diff after Phase 3. The merge/cascade recipe and Room-migration-collision handling in this ADR remain in force.
**Date:** 2026-05-19
**Context PRs:** #97 (W6), #98 (W7), #99 (R5.1)

## Context

The 2026-05-19 session shipped three features (W6 Search, W7 Recents, R5.1 Upload) in parallel across two worktrees. W6 and W7 shared `.claude/worktrees/w6-w7-search-recents` because the original plan was a single PR; W7 ended up stacked on W6's DS atom changes (`FoldioEmptyState.iconPlate`, `FoldioErrorState` 160dp Retry) and depended on them for golden validation.

The user wanted three review-able stacked PRs ordered from least-controversial to most-controversial. The plan needed to:

1. Split a single integration branch into clean per-feature branches.
2. Open the three PRs with explicit `base` cascading (PR #98 base = `feature/w6-search`; PR #99 base = `feature/w7-recents`).
3. Survive squash-merges of the lower PRs without breaking the upper PRs.

Three problems surfaced during execution:

- **Cross-cutting docs commits** (commit `791743b docs(w6/w7): lock open decisions`) touched both W6's and W7's acceptance spec files. The W6-only branch had to split it into a W6-portion-only commit; the W7 portion was dropped because the surgical split moved W7 docs to a different branch.
- **Post-squash duplicate-commit conflicts**. When PR #97 (W6) squash-merged, main contained the W6 changes as a single commit. PR #98's branch still had the original W6 commits in its history — git saw them as duplicate content vs main and reported `mergeable: CONFLICTING`. Same cascade for PR #99 after PR #98 merged.
- **Room v3 migration collision**. W6 added `recent_searches` as DB v3 (`MIGRATION_2_3`). R5.1's earlier rebase had added `pending_uploads` as DB v3 (same migration name). After W6 merged, R5.1 needed to bump to v3→v4.

## Decision

When running parallel feature tracks that will become stacked PRs, follow this workflow:

### 1. During development

- Use one worktree per logically-independent track.
- If two features share a worktree (because they share atoms), keep commits clearly classified: `feat(search):`, `feat(recents):`, etc. Avoid cross-cutting commits.
- If a cross-cutting commit IS needed (e.g., a docs commit that locks decisions for both features), expect to split it during the surgical-split phase.

### 2. Surgical split (before opening PRs)

1. From `main`, `git checkout -b feature/A` and cherry-pick A-only commits in chronological order.
2. From `feature/A`, `git checkout -b feature/B` and cherry-pick B-only commits.
3. Rebase any third dependent branch onto `feature/B`.
4. Build-verify each branch in isolation: `./gradlew :androidApp:assembleDebug` + `validateDebugScreenshotTest`.
5. For cross-cutting commits, use `git cherry-pick --no-commit <sha>`, manually adjust the index (`git rm` files that belong to the other branch), and commit with a renamed message.

### 3. PR opening

- Use `gh pr create --base <previous-branch> --head <next-branch>` to explicitly set the base.
- In each PR body, list the stack position:
  ```
  Stack: PR #N of M — base: feature/<previous>
  - #1 → base: main
  - #2 → base: feature/<bottom>  ← THIS PR
  - #3 → base: feature/<middle>
  ```

### 4. Cascade on each merge

When the bottom PR merges (squash):

1. `gh pr merge <bottom-pr> --squash` (do NOT use `--delete-branch` yet).
2. **Immediately** `gh pr edit <next-pr> --base main` to retarget the dependent PR.
3. **Then** `git push origin --delete <bottom-branch>` to delete the merged branch.
4. Locally: `git fetch origin && git checkout <next-branch> && git rebase --onto origin/main <old-base-head> <next-branch>`. The `--onto` form drops the now-duplicate-on-main commits and replays only the dependent feature's own commits.
5. Force-push: `git push origin <next-branch> --force-with-lease`.
6. Wait ~10 seconds for GitHub to recompute mergeability (it reports `UNKNOWN` briefly).

### 5. Migration collisions

When two stacked branches both add a Room migration at the same version pair:

- The branch that lands FIRST keeps its migration at the originally-planned version.
- The upper-stack branch bumps to the next version pair (e.g., `MIGRATION_2_3` → `MIGRATION_3_4`), renames the migration file, renames the schema JSON, and updates `addMigrations(...)` to chain both.
- Resolve during the rebase that follows the lower PR's merge.

## Why not stacked-PR tooling (Graphite, ghstack, jj)

These tools are great when the team commits to them. For a multi-week project where one author handles the stack: the explicit `git rebase --onto` cascade is transparent, reviewable on a per-commit basis, and doesn't add tooling dependencies. The 4-PR stack in this session took ~20 minutes of cascade work after merges, well within budget.

## Consequences

- **Pro:** Each feature lands as a focused, reviewable squash-merge commit on main.
- **Pro:** The post-squash duplicate-commit problem is well-defined and resolvable via `git rebase --onto`.
- **Pro:** Cross-cutting commits get explicit handling rather than accidentally bringing one feature's docs into another's PR.
- **Con:** Requires understanding `git rebase --onto`, which trips up engineers used to plain `git rebase`.
- **Con:** Force-pushes upper-stack branches multiple times during the cascade. Reviewers see "Force-pushed" notices on PRs they may have already reviewed; mitigated by pushing only between phases (not mid-review).
- **Con:** The branch-deletion ordering is mandatory: if you `--delete-branch` before retargeting the dependent PR, GitHub may auto-close the dependent PR irrecoverably. Captured separately as a foundational rule in [[feedback_stacked_pr_base_deletion]].

## References

- `[[feedback_stacked_pr_squash_rebase]]` — operational recipe with shell commands
- `[[feedback_stacked_pr_base_deletion]]` — the rule about retargeting before deletion (precedes this ADR)
- `[[feedback_room_migration_collision]]` — concrete handling of migration version conflicts
- 2026-05-19 session log: `[[session_2026_05_19_w6_w7_r5_stack]]`
