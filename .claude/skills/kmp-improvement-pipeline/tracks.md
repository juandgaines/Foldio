# Tracks

The canonical phase flow for each of the three improvement tracks. Read the track that matches the work you're about to do — don't mix tracks in one pipeline run.

All tracks share the same 0–7 phase numbering as `kmp-feature-pipeline` so mental models align. Phase 0 is always "create branch" and Phase 4 is always "gradle build, mandatory gate" — they don't vary by track and aren't re-described here.

---

## Track A — Bugfix / Hotfix

**When to use:** A reported bug needs triage, a surgical fix, a regression test, and evidence the bug is closed. Covers everything from a single-line crash fix to a multi-layer race condition.

**Two sub-variants:**
- **Standard Bugfix** — normal severity (P1/P2/P3), full phase flow with the two fix loops.
- **Hotfix** — P0 only: prod down, security issue, data loss, or active user impact. Compresses review and skips fix-loop-1. See `examples/fix-loops.md` § Hotfix.

### Phase breakdown

| Phase | Agent(s) | Inputs | Outputs |
|---|---|---|---|
| 0. Branch | team lead | bug ID / slug | `fix/<bug-slug>` (standard) or `hotfix/<bug-slug>` (P0) |
| 1. TRIAGE | `spec-analyzer` solo | bug report, `docs/spec-sections/`, `docs/acceptance-criteria/AC-*.md`, `docs/deviations/wave-1-auth-deviations.md` | `docs/improvements/BUG-<NNN>-<slug>.md` — reproduction, root-cause hypothesis, REGRESSION/SPEC-VIOLATION/INTENDED classification, affected AC list, proposed single-agent fix scope. Cross-references deviations. See `triage-protocol.md`. |
| 2. DESIGN | **skipped by default.** Only spawn `designer` in audit mode if triage flagged a visual regression | (rare) `docs/design-cache/bug-<NNN>-delta.md` |
| 3. CODE | **ONE** dev agent chosen from {`shared-dev`, `presentation-dev`, `android-dev`, `ios-dev`} based on triage root-cause layer. **No `TeamCreate`** when solo. Spawn multi-agent only if the bug genuinely spans layers (rare — <20% of bugs) | the fix + **regression test** in the same commit |
| 4. BUILD | team lead | — | `./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64` green. **Mandatory even for hotfix** — hotfix speed is not license to ship broken code |
| 5. TEST | same dev agent who wrote the fix | fix commit + existing test suite | new regression test (fails without fix, passes with fix — hard rule 10) + `./gradlew :composeApp:allTests` green |
| 6. REVIEW | `code-reviewer` solo. `designer` joins via `TeamCreate` **only if Phase 2 ran** (visual bug) | fix commit + regression test | `docs/reviews/bug-<NNN>-code-review.md` — PASS / FAIL / PASS WITH ISSUES |
| 7. ACCEPTANCE | `acceptance-verifier` solo | triage report + fix + regression test + (if applicable) deviations doc if closing a `DEV-NNN` | `docs/reviews/bug-<NNN>-acceptance.md` — status **BUG CLOSED** or **BUG OPEN** |

### Acceptance shape (Track A)

```markdown
# Acceptance: BUG-<NNN>-<slug>
## Status: BUG CLOSED | BUG OPEN

## 1. Reproduction no longer fires
- PASS/FAIL — Evidence: the regression test at `<path>:Test.kt:<line>` runs green; the test was verified to fail against the pre-fix commit at `<sha>`.

## 2. No regression in affected ACs
| AC | Previous status | Current status | Evidence |
|---|---|---|---|
| AC-NNN-XXX | PASS | PASS | <file:line> |

## 3. No new deviations introduced (hard rule 9)
- PASS/FAIL — diff of `docs/deviations/` is empty OR new entries approved by user

## Verdict
BUG CLOSED / BUG OPEN + rationale
```

### When `shared-dev` is idle (Bugfix)

Pure-UI bugs (the common case — crashes in Compose recomposition, state leaks in ViewModels, layout jank). Don't spawn `shared-dev` just to be thorough; read the triage report and dispatch only the agent whose layer owns the root cause.

### Hotfix sub-variant — what changes

- Branch is `hotfix/<slug>`, not `fix/<slug>` — signals fast-track PR to reviewers
- Phase 2 unconditionally skipped (even for visual issues — tickets the visual cleanup as follow-up)
- Phase 6: `code-reviewer` issues PASS/BLOCK only. WARN and NOTE severities become follow-up bugfix tickets, **not fix-loop triggers**. Only CRITICAL (architecture/security/correctness) triggers BLOCK.
- Fix-loop-1 **skipped** — any reviewer pushback either blocks the hotfix (escalate) or becomes a follow-up
- Fix-loop-2 **still runs** — acceptance gaps mean the hotfix doesn't actually close the bug, which is always fatal
- Phase 4 + 5 are **not** compressed — build and full test suite still mandatory

---

## Track B — Design System Migration

**When to use:** A cross-cutting design-system delta already prepared in Figma (colors, typography, tokens, component bindings) needs faithfully applying to `core/designsystem/` and all consuming screens. The **light-theme work** (11 Figma pages, `Foldio Colors` variable collection with 30 variables, WCAG AA contrast overrides) is the reference model for this track.

**Defining characteristic:** the Figma work already exists. You are NOT creating new designs — you are translating existing Figma into code.

### Phase breakdown

| Phase | Agent(s) | Inputs | Outputs |
|---|---|---|---|
| 0. Branch | team lead | migration slug | `feature/ds-migration-<slug>` (sized like a feature branch — work is feature-scale) |
| 1. AUDIT | `designer` solo in composite audit-then-code-delta mode | Figma file (via MCP), existing `docs/design-cache/<slug>.md` (the designer-authored cache, e.g., `light-theme.md`), current DS code at `core/designsystem/**` | `docs/improvements/DSM-<NNN>-<slug>-code-delta.md` — per-variable value deltas, per-component binding changes, per-screen consumer inventory, Figma-only overrides that must become code overrides (e.g., `onSurfaceVariant #5A5A68`, `onPrimary #0F0F11`), test impact list, risk-ordered rollout plan |
| 2. DESIGN | **skipped** | — | Phase 2 exists in other tracks to *create* design artifacts. In DSM the artifacts already exist in Figma and in the design cache. Running Phase 2 here would re-design work the designer has already finalized. |
| 3. CODE | `presentation-dev` solo by default. `android-dev` added only if Android-specific drawables / vectors need updating (rare — Compose Multiplatform covers most assets). **No `TeamCreate` when solo.** `shared-dev` always idle | code delta doc + design cache + screenshots | updated `core/designsystem/` + screen call-sites that use changed tokens |
| 4. BUILD | team lead | — | both gradle targets green |
| 5. TEST | `presentation-dev` solo | fix commit | Full existing `./gradlew :composeApp:allTests` green. **New tests only if a DS component's contract changed** — DSM Phase 5 frequently adds zero tests; the primary deliverable is "nothing visible is broken, everything looks right" |
| 6. REVIEW | `code-reviewer` + `designer` via **`TeamCreate`** (mandatory parallel peers — designer re-audits Figma-vs-code pixel fidelity) | migration commit | `docs/reviews/dsm-<NNN>-<slug>-code-review.md` + `docs/design-cache/<slug>-code-audit.md` |
| 7. ACCEPTANCE | `acceptance-verifier` solo | code delta doc + code review + design audit | `docs/reviews/dsm-<NNN>-<slug>-acceptance.md` — status **APPLIED** or **INCOMPLETE** |

### Acceptance shape (Track B)

```markdown
# Acceptance: DSM-<NNN>-<slug>
## Status: APPLIED | INCOMPLETE

## 1. Code delta coverage
| Delta item | Status | Evidence |
|---|---|---|
| <variable or component> | APPLIED / MISSING | <file:line> |

## 2. Visual audit (from designer re-audit in Phase 6)
- Total screens audited: N
- Screens matching Figma: M
- Pixel delta ≤ <threshold> per screen: M/N

## 3. Figma-only contrast overrides applied in code
- PASS/FAIL for <override 1 — e.g., onSurfaceVariant #5A5A68>
- PASS/FAIL for <override 2 — e.g., onPrimary #0F0F11>

## 4. No regression in existing ACs
- Sample re-verification of <K> ACs from existing AC-NNN files: all PASS
- Full test suite: `./gradlew :composeApp:allTests` — PASS

## Verdict
APPLIED / INCOMPLETE + rationale
```

### When `shared-dev` is idle (DSM)

**Nearly always.** DS migrations change how the app *looks*, not what it *does*. The domain layer, data layer, DI modules, Room entities — none of them care what color a button is. The one exception: if a domain type (e.g., `DataError.toUiText()` mapping) genuinely needs updating because the DS introduced a new semantic category, then spawn `shared-dev` for that specific edit. This has never been necessary for Foldio.

### Light-theme reference

The light-theme work (see `docs/design-cache/light-theme.md`) is the canonical DSM Phase 1 input:
- 11 top-level Figma pages at x=20696 mirroring the dark region
- `Foldio Colors` variable collection with 30 variables × 2 modes (Light/Dark)
- 2 Figma-only contrast overrides flagged for code: `onSurfaceVariant #5A5A68`, `onPrimary #0F0F11`
- 500px gutter between dark/light regions, WCAG AA verified

When the first real DSM run kicks off, Phase 1 is compressed: the designer doesn't need to audit Figma from scratch, only to produce the code-delta inventory. See `examples/phase-dispatches.md` § DSM Phase 1.

---

## Track C — Feature Upgrade

**When to use:** An existing, working feature gets scope added without breaking its current acceptance criteria. Examples: adding 2FA to auth, adding optimistic locking to an existing sync repository, adding annotation support to file preview, resolving `DEV-001` by parsing server error details.

**Defining characteristic:** the work is **additive**. Existing ACs from the feature's original spec must continue to pass. No existing test is modified unless the contract it tests intentionally changes.

### Phase breakdown

| Phase | Agent(s) | Inputs | Outputs |
|---|---|---|---|
| 0. Branch | team lead | upgrade slug | `feature/<feature>-upgrade-<slug>` |
| 1. DELTA | `spec-analyzer` solo | upgrade spec (a new spec section OR a user description pasted inline), existing `AC-<NNN>-<feature>.md`, current implementation dirs | `docs/improvements/UPG-<NNN>-<slug>.md` — additive new ACs (`UPG-NNN-001`, `UPG-NNN-002`, ...), **regression risk list** (existing ACs that might break + why), agent scope declaration, `Resolves: DEV-NNN` if closing deviations, GAP-NNN for ambiguities |
| 2. DESIGN | `designer` in audit-then-create mode — **only if the upgrade has UI surface**. Skipped for pure backend upgrades | updated `docs/design-cache/<feature>.md` + `docs/design-cache/<feature>-upgrade-<slug>-delta.md` |
| 3. CODE | Full feature team (`shared-dev` + `presentation-dev` + platform devs as needed) via **`TeamCreate`** (mandatory — multi-agent upgrades can collide on the feature's existing files just like Wave-1 did). `shared-dev` idle only for pure-presentation upgrades | additive code + backward-compat adapters where old contracts still need to work |
| 4. BUILD | team lead | — | both gradle targets green |
| 5. TEST | `shared-dev` + `presentation-dev` test agents via **`TeamCreate`** | code commits + upgrade delta doc | new tests for new ACs + existing tests still green (rule 11 — no existing-test modification) |
| 6. REVIEW | `code-reviewer` + `designer` via **`TeamCreate`**. `designer` dropped only for **pure backend** upgrades (no UI surface touched) | code commits | `docs/reviews/upg-<NNN>-<slug>-code-review.md` + `docs/design-cache/<slug>-code-audit.md` if designer participated |
| 7. ACCEPTANCE | `acceptance-verifier` solo | upgrade delta (both new ACs and regression risk list) + existing AC baseline + (if applicable) deviations doc | `docs/reviews/upg-<NNN>-<slug>-acceptance.md` — status **UPGRADED** or **INCOMPLETE** |

### Acceptance shape (Track C)

```markdown
# Acceptance: UPG-<NNN>-<slug>
## Status: UPGRADED | INCOMPLETE

## New ACs (from UPG-<NNN>-<slug>.md)
- UPG-<NNN>-001 — PASS — Evidence: <file:line>
- UPG-<NNN>-002 — PASS — Evidence: <file:line>
- ...

## Regression Check (existing ACs from the Regression Risk List)
- AC-NNN-XXX — PASS (baseline preserved) — Evidence: <file:line>
- AC-NNN-YYY — PASS — Evidence: <file:line>
- ...

## Deviation Resolution (if applicable)
- DEV-NNN — RESOLVED — previously FAIL ACs <AC-NNN-XXX, AC-NNN-YYY> now PASS. Evidence: <file:line>. (See `deviation-resolution.md` for post-merge edit protocol.)

## Full test suite
- `./gradlew :composeApp:allTests` — PASS (count: K)

## Verdict
UPGRADED / INCOMPLETE + rationale
```

### When `shared-dev` is idle (Upgrade)

Only when the upgrade is purely presentation-layer and the existing `shared-dev` contracts are sufficient — e.g., "add a dark-mode toggle in Settings that reads an existing `ThemePreference` already provided by `SettingsRepository`". For most upgrades `shared-dev` has real work (new fields, new endpoints, new mappers).

### Backward-compat rules for Upgrade track

1. **Never rewrite an existing public API.** Add new methods / types / fields alongside the old ones. If a rewrite is genuinely necessary, STOP and escalate — the work is now bigger than an upgrade.
2. **Never modify a passing test.** If it fails after your code change, you broke something.
3. **Deviation resolution is the exception** — if the upgrade closes `DEV-NNN` by deliberately changing a contract (e.g., DEV-001: `DataError.Remote` enum → sealed class), document it in the Phase 1 delta and update the affected tests. These updates must be in the same commit as the contract change.

---

## Cross-track rules

### Agent scope boundaries are unchanged

Read `kmp-feature-pipeline/scope-boundaries.md` — every rule there applies verbatim. `shared-dev` never touches UI, `presentation-dev` owns `core/designsystem/`, `android-dev` owns `androidMain/`, etc. Improvement work does not relax these boundaries.

### Single-agent dispatches skip `TeamCreate`

When Phase 3 or Phase 5 or Phase 6 dispatches only one agent, **skip `TeamCreate` entirely**. This is the Rule 1 amendment in `SKILL.md`. Dispatch the agent directly via `Agent({...})` with no `team_name`. Single-agent dispatches have no collision risk and no coordination need, so the ceremony adds nothing.

**Multi-agent phases still require `TeamCreate`:** Phase 3 of Upgrade track, Phase 5 of Upgrade track, Phase 6 of DSM and Upgrade tracks, and any Phase 3 of Bugfix where the bug truly spans layers.

### State the track + compression explicitly at Phase 0

When creating the branch, announce it in the same turn. Example:

> Running **Bugfix** track for BUG-004-login-empty-email-crash. Compression: Phase 2 skipped (non-visual), Phase 3 single-agent (`presentation-dev`), Phase 6 code-reviewer solo (no designer peer). Branch: `fix/login-empty-email-crash`.

Silent track selection corrupts the pipeline — downstream phases need to know which acceptance format to use, which reviewers to spawn, and whether to expect a regression test as a deliverable.
