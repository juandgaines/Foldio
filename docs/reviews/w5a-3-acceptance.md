# W5a-3 — Acceptance Verification (Phase 7)

> Branch `feature/w5a-failed-transfers`, HEAD `ab74515` + `42f0493`. Verifier: acceptance-verifier agent.
> **Verdict: 58/58 in-scope PASS, 0 FAIL, 1 PARTIAL (deviation, not defect). CLEARED for merge.**

## Scope
Checklist `docs/acceptance-criteria/AC-W5a-3-failed-recent.md`. The Recent section + Recent chip are **DESCOPED** (maintainer decision) — 16 Recent-related ACs (AC-W5a-3-025..038, REL-W5a-3-003/005, OFF-W5a-3-003, PERF-W5a-3-002/003/004, DUR-W5a-3-003, ERR-W5a-3-005/006, DS-W5a-3-003, GAP-W5a-3-001) marked **N/A**, not failed.

## Result
- **Failed section** (data model, rendering, section actions, retry logic, Failed chip): all PASS.
- **Cross-cutting** (REL/SEC/OFF/PERF/DUR/platform/edge): all PASS or N/A. Spot-checked: retry-keeps-row-on-failure (REL-W5a-3-004) ✓, failure-time ordering (AC-W5a-3-004) ✓, Clear = UI-only (DUR-W5a-3-001/002) ✓.
- **TAB-W5a-3-001**: Failed renders in the existing single-column body; tablet two-column adaptive remains deferred under the existing W5a-2 TAB-001 deviation (→ W5a-4 / W6).

## PARTIAL / Deviation
- **AC-W5a-3-019** — Failed row removed optimistically on successful enqueue rather than on running-progress confirmation. Resolves an `[AMBIGUOUS]` AC; recorded as [DEV-W5a-3-001](../deviations/DEV-W5a-3-001-optimistic-retry-removal.md). Not a defect.

## Phase 6 inputs
code-reviewer PASS (`w5a-3-failed-review.md`), designer PASS (`../design-cache/w5a-3-failed-audit.md`; chip row scrolls so the 5th FAILED chip is reachable; Clear-all red applied; 2 minor cosmetics deferred).
