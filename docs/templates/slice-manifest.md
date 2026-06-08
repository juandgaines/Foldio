# Slice manifest — `<unit-of-work>`

> **Phase 2.5 (SLICE) artifact.** Copy this template to `docs/slice-manifests/<unit>.md`, fill it in
> from the Phase-1 acceptance checklist + Phase-2 design cache, validate it against the checklist at the
> bottom, then pre-create the branches and start Phase 3. One row = one stacked PR (target ≤400, hard
> max 500 production LOC). See `.claude/skills/kmp-feature-pipeline/SKILL.md` "Phase 2.5 SLICE",
> `git-flow.md` §6, and ADR-027.

**Unit of work:** `<wave / feature / upgrade id>`
**Source spec / checklist:** `<path to acceptance checklist>`
**Slicing seam:** `layer` (domain→data→UI→DI, for infra) · `behavior` (read→write→polish, for features) · `mixed`
**Budget:** 400 production LOC per slice = **target**; **500 = hard max** (`scripts/pr-size-check.sh`, Phase 4 gate). 401–500 passes with a WARN; >500 is BLOCKED.

## Stack

| # | slice-id | title | scope (paths / layers) | base branch | branch name | est LOC | depends-on | ACs covered |
|---|----------|-------|------------------------|-------------|-------------|--------:|------------|-------------|
| 1 | `<unit>-s1-<name>` | <what it adds> | `feature/x/domain/`, `feature/x/data/` | `main` | `feature/<unit>-s1-<name>` | ~320 | — | AC-001, AC-002 |
| 2 | `<unit>-s2-<name>` | <what it adds> | `feature/x/presentation/` | `feature/<unit>-s1-<name>` | `feature/<unit>-s2-<name>` | ~290 | s1 | AC-003, AC-004 |
| 3 | `<unit>-s3-<name>` | <what it adds> | `feature/x/data/`, `core/...` | `feature/<unit>-s2-<name>` | `feature/<unit>-s3-<name>` | ~350 | s2 | AC-005 |

> Keep titles describing **content**, not numbers (`version-list-ui`, not `part-2`). A reviewer should
> know what a branch contains from its name alone.

## Per-slice notes (optional)

- **s1 — <name>:** <what compiles standalone here; any interface added without its impl; risks>
- **s2 — <name>:** <…>
- **s3 — <name>:** <…>

## Validation checklist (all must be ✅ before pre-creating branches)

- [ ] **AC coverage is total and disjoint** — every acceptance criterion appears in exactly one slice's
      "ACs covered"; none orphaned, none double-counted.
- [ ] **Each slice ≤400 est LOC** (hard max 500) — anything larger is split further now, before code.
      Aim for the 400 target; treat 401–500 as a deliberate, justified exception, not a habit.
- [ ] **Each slice compiles standalone** — it may add an interface ahead of its impl, but must never
      reference a class introduced by a *later* slice (no forward references up the stack).
- [ ] **`depends-on` forms a valid linear stack** — `base branch` of slice N is slice N-1 (or earlier /
      `main`); no cycles; the order is buildable top-to-bottom.
- [ ] **Branch names are content-descriptive** kebab-case, not `part-1` / `part-2`.
- [ ] **Test placement decided** — each slice's tests live on that slice's branch (or the next slice if
      the test infra doesn't exist yet); tests don't count toward the LOC budget.

## After approval

```bash
git checkout main && git pull origin main
git branch feature/<unit>-s1-<name> main
git branch feature/<unit>-s2-<name> feature/<unit>-s1-<name>
git branch feature/<unit>-s3-<name> feature/<unit>-s2-<name>
# Then Phase 3, one slice at a time, in dependency order. See git-flow.md §6.
```
