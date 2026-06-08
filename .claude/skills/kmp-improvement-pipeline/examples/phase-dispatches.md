# Phase dispatch templates

Copy-pasteable `Agent` / `TeamCreate` / `SendMessage` tool calls for each (track × phase) cell in the improvement pipeline. Substitute `<NNN>`, `<slug>`, `<feature>`, etc. before dispatching.

All templates assume you've already created the track-appropriate branch per `kmp-feature-pipeline/git-flow.md` § 0.

- **Bugfix:** `git checkout -b fix/<bug-slug>`
- **Hotfix:** `git checkout -b hotfix/<bug-slug>`
- **DS Migration:** `git checkout -b feature/ds-migration-<slug>`
- **Upgrade:** `git checkout -b feature/<feature>-upgrade-<slug>`

You've also **announced the track explicitly** at Phase 0 (hard rule 12). Example: "Running **Bugfix** track for BUG-004-login-empty-email-crash. Compression: Phase 2 skipped (non-visual), Phase 3 single-agent (`presentation-dev`), Phase 6 `code-reviewer` solo."

---

# Track A — Bugfix

## Bugfix Phase 1 — TRIAGE (single agent, no team)

```
Agent({
    subagent_type: "spec-analyzer",
    description: "Triage BUG-<NNN>",
    prompt: `Triage the following bug for the Foldio project.

Bug report (user-provided):
<paste the report verbatim — reproduction steps, environment, observed vs expected>

Your job is to produce a triage document per \`.claude/skills/kmp-improvement-pipeline/triage-protocol.md\`. NOT a fresh acceptance checklist.

Steps:
1. Read triage-protocol.md in full for the template, severity taxonomy, and classification decision tree.
2. Cross-reference against \`docs/spec-sections/<NNN>-<name>-spec.md\` and \`docs/acceptance-criteria/AC-<NNN>-<name>.md\` to classify: REGRESSION / SPEC_VIOLATION / INTENDED / AMBIGUOUS.
3. Cross-reference against \`docs/deviations/wave-1-auth-deviations.md\` — if this bug matches a known DEV-NNN, decide: known deferral (close the triage), or escalation-worthy (flag for user).
4. Identify the root-cause layer (domain / data / presentation / platform-android / platform-ios / design-system) with file:line evidence from Grep/Read.
5. Propose a fix scope: single owning agent + 1-2 sentence strategy. Flag multi-agent only if truly cross-layer.
6. Write a regression test plan: test file path, test name, failing assertion, passing assertion.

Output: \`docs/improvements/BUG-<NNN>-<slug>.md\` following the template in triage-protocol.md § Triage report template.

Do NOT write a fix. Do NOT create new DEV-NNN entries (hard rule 9). If the bug is AMBIGUOUS, escalate to the user — do not proceed to Phase 3.`,
    run_in_background: true,
    mode: "auto"
})
```

## Bugfix Phase 3 — FIX (single agent, NO TeamCreate)

Substitute the subagent type based on the triage report's root-cause layer. Shown here for a presentation-layer bug.

```
Agent({
    subagent_type: "presentation-dev",
    name: "presentation-dev-bugfix",
    description: "Fix BUG-<NNN>",
    prompt: `Fix BUG-<NNN> per \`docs/improvements/BUG-<NNN>-<slug>.md\`.

Triage root cause: <copy the root-cause hypothesis from the triage doc>
Proposed fix strategy: <copy the strategy sentence from the triage doc>
Affected ACs to preserve: <list from triage doc — "Must not regress after fix" column>

Your fix MUST:
1. Apply the minimum code change that resolves the root cause. Do NOT refactor surrounding code.
2. Touch only files within the root-cause layer (your scope per kmp-feature-pipeline/scope-boundaries.md).
3. Land with a regression test in the same commit (hard rule 10 — improvement pipeline).
   - Write the test FIRST
   - Run it to verify it fails against current code
   - Apply the fix
   - Run it to verify it passes
4. Run \`./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64 :composeApp:allTests\` before you finish. The full suite must stay green (hard rule 11 — existing tests are locked baseline).

Do NOT introduce new DEV-NNN entries (hard rule 9). If the proper fix requires architecture changes out of scope for a bugfix, STOP and report back — this becomes an Upgrade, not a Bugfix.

When done, report: (a) files touched, (b) test file + test name of the new regression test, (c) pre-fix commit sha that proves the test fails without the fix, (d) full suite result.`,
    run_in_background: true,
    mode: "auto"
})
```

## Bugfix Phase 5 — TEST (same agent, verification)

Phase 5 is typically a verification step rather than a fresh dispatch — the regression test already landed in Phase 3 per hard rule 10. Run the tests yourself as team lead:

```
Bash("./gradlew :composeApp:allTests 2>&1 | tail -30")
```

If new failures appear, SendMessage the Phase 3 agent with the failure output. Do NOT proceed to Phase 6 until the suite is fully green.

## Bugfix Phase 6 — REVIEW (code-reviewer solo, no team unless visual)

Default case — non-visual bug, `code-reviewer` solo, no `TeamCreate`:

```
Agent({
    subagent_type: "code-reviewer",
    description: "Review BUG-<NNN> fix",
    prompt: `Review the fix for BUG-<NNN>.

Context:
- Triage report: \`docs/improvements/BUG-<NNN>-<slug>.md\`
- Fix commit: \`<sha>\` (files: <list from Phase 3 report>)
- Regression test: <file:test-name from Phase 3 report>

Checklist:
1. The fix actually addresses the root cause named in the triage (not a symptom workaround).
2. Scope is surgical — no unrelated refactoring, no files touched outside the root-cause layer.
3. The regression test fails against the pre-fix commit sha and passes against the fix commit sha. Verify by reading the test and the touched file(s).
4. No existing tests were modified (rule 11). Grep the diff for \`*Test.kt\` changes other than the new regression test.
5. No new DEV-NNN entries introduced (rule 9). Grep \`docs/deviations/\` diff.
6. Architecture compliance (per kmp-architecture skill — domain has zero platform imports, Result type usage, coroutine correctness, error handling, security).

Write the review to \`docs/reviews/bug-<NNN>-<slug>-code-review.md\` with:
- Status: PASS / FAIL / PASS WITH ISSUES
- Critical issues (MUST FIX before merge)
- Warnings (SHOULD FIX but non-blocking)
- Commendations

Do NOT edit production code.`,
    run_in_background: true,
    mode: "auto"
})
```

**If the bug is visual** (triage flagged a UI regression and Phase 2 ran), use `TeamCreate` and spawn both `code-reviewer` and `designer` in parallel, following the feature-pipeline Phase 6 template.

## Bugfix Phase 7 — ACCEPTANCE (single agent, no team)

```
Agent({
    subagent_type: "acceptance-verifier",
    description: "Verify BUG-<NNN> closed",
    prompt: `Verify BUG-<NNN> is closed per the Bugfix track acceptance shape in \`.claude/skills/kmp-improvement-pipeline/tracks.md\` § Track A.

Inputs:
- Triage report: \`docs/improvements/BUG-<NNN>-<slug>.md\`
- Fix commit: <sha>
- Regression test: <file:test-name>
- Code review: \`docs/reviews/bug-<NNN>-<slug>-code-review.md\`
- (If applicable) resolves DEV-NNN: see resolves: frontmatter in triage doc

Verify:
1. **Reproduction no longer fires.** Evidence: the regression test runs green. The test was verified to fail against the pre-fix commit sha <sha>.
2. **No regression in affected ACs.** Run the full existing test suite via \`./gradlew :composeApp:allTests\`. Spot-check 3-5 ACs from the triage doc's "Affected ACs" table and cite file:line for each.
3. **No new deviations introduced** (hard rule 9). Grep \`docs/deviations/\` — any new entries must have been pre-approved by the user.
4. **If resolves: DEV-NNN in triage doc** — include a Deviation Resolution section per \`deviation-resolution.md\` § Step 3.

Output: \`docs/reviews/bug-<NNN>-<slug>-acceptance.md\` with status **BUG CLOSED** or **BUG OPEN**, per-check table, and verdict. If BUG OPEN, recommend fix-loop-2 scope.`,
    run_in_background: true,
    mode: "auto"
})
```

---

# Track B — Design System Migration

## DSM Phase 1 — AUDIT (designer solo, no team)

Example shown for applying the existing light-theme Figma work to code. Substitute `light-theme` for any other migration slug.

```
Agent({
    subagent_type: "designer",
    description: "Audit <slug> Figma delta vs code",
    prompt: `Produce a code-impact inventory for applying the <slug> Figma work to code. This is Phase 1 of the DS Migration track — audit mode, read-only. You are NOT designing new screens.

Inputs:
- Existing design cache: \`docs/design-cache/<slug>.md\` (you wrote this in an earlier session — it contains the variable collection, contrast overrides, technique notes)
- Current code: \`composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/FoldioColors.kt\`, \`core/designsystem/FoldioTheme.kt\`, \`core/designsystem/**/*.kt\`
- Screen consumers: \`composeApp/src/commonMain/kotlin/com/plcoding/foldio/**/presentation/**/*.kt\` (grep for direct \`Color(\`, \`MaterialTheme.colorScheme\`, \`FoldioColors.\` usage)

MANDATORY: Load the \`figma:figma-use\` skill BEFORE calling any \`mcp__figma__use_figma\` tool.

Output: \`docs/improvements/DSM-<NNN>-<slug>-code-delta.md\` with these sections:

1. **Variable value deltas** — for each variable in the Figma collection whose code value differs, list:
   - Variable name (e.g., \`onSurfaceVariant\`)
   - Current code value + file:line (e.g., \`#787880 in FoldioColors.kt:42\`)
   - Target value (e.g., \`#5A5A68\`)
   - Notes (e.g., "Figma-only override for WCAG AA compliance on light placeholder text")

2. **DS component binding changes** — for each DS component whose theme binding must update, list the component file, the binding line, and the new binding. Focus on components that reference hardcoded colors rather than MaterialTheme tokens.

3. **Screen consumer inventory** — grep for screens that use changed tokens. List file paths. Flag any that use hardcoded \`Color(\` instead of \`MaterialTheme.colorScheme.*\` as pre-existing violations to fix in passing.

4. **Figma-only overrides that MUST become code overrides** — list these with MUST-APPLY severity. For light-theme these are: \`onSurfaceVariant #5A5A68\`, \`onPrimary #0F0F11\`. Cite the Figma node ID where each override lives.

5. **Android drawable deltas** (if any) — vector assets that need light-variant counterparts. Usually empty for Compose Multiplatform projects.

6. **Test impact** — grep for test files that reference specific color hex values. These may need updating, but only if the contract they test intentionally changes. Flag them, don't modify them.

7. **Risk / rollout** — screens most likely to visually shift, ordered by risk. Include 2-3 sentence rationale per screen.

Do NOT modify Figma. Do NOT modify source code. This phase is read-only audit.`,
    run_in_background: true,
    mode: "auto"
})
```

## DSM Phase 3 — MIGRATE (presentation-dev solo, no team)

```
Agent({
    subagent_type: "presentation-dev",
    name: "presentation-dev-dsm",
    description: "Apply <slug> DS delta to code",
    prompt: `Apply the DS migration delta for <slug>.

Inputs:
- Code delta: \`docs/improvements/DSM-<NNN>-<slug>-code-delta.md\`
- Design cache: \`docs/design-cache/<slug>.md\`
- Screenshots (if available): \`docs/design-cache/screenshots/<slug>/\`

Your scope per \`kmp-feature-pipeline/scope-boundaries.md\`:
- ALL of \`core/designsystem/\`
- Screen call-sites in \`commonMain/**/presentation/**\` that use changed tokens

\`shared-dev\` is NOT on this team (DSM rule — shared-dev is idle for design-system migrations). If you find a domain-layer issue, STOP and report back. Do not touch domain/data/DI.

Mandatory items from the delta:
1. Apply every variable value delta listed in § 1 of the code delta doc.
2. Apply the Figma-only overrides listed in § 4 — these are MUST-APPLY severity.
3. Update DS component bindings per § 2.
4. Replace hardcoded \`Color(\` in screen consumers with \`MaterialTheme.colorScheme.*\` per § 3 (pre-existing violations).

Rule 11 reminder: do NOT modify existing tests to make them green. If a test fails because it hardcoded a color expectation, flag it in your report — do not edit it. The team lead will decide whether the contract change is intentional.

After changes:
1. Run \`./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64\`
2. Run \`./gradlew :composeApp:allTests\`
3. Report back: files touched, overrides applied, any failing tests, any delta items deferred with rationale.`,
    run_in_background: true,
    mode: "auto"
})
```

## DSM Phase 6 — REVIEW (code-reviewer + designer via TeamCreate, mandatory)

```
TeamCreate({
    team_name: "<slug>-dsm-review-team",
    description: "Phase 6 review team for DSM-<NNN>-<slug>: code-reviewer + designer",
    agent_type: "team-lead"
})
```

Then one message with both `Agent` calls:

```
Agent({
    subagent_type: "code-reviewer",
    team_name: "<slug>-dsm-review-team",
    name: "code-reviewer-dsm",
    description: "Code review for DSM-<NNN>",
    prompt: `Review the DS migration implementation for DSM-<NNN>-<slug>.

Context:
- Code delta: \`docs/improvements/DSM-<NNN>-<slug>-code-delta.md\`
- Design cache: \`docs/design-cache/<slug>.md\`
- Files touched: \`core/designsystem/\` + screen consumers

Checklist:
1. Every delta item in the code-delta doc is applied. Grep the doc's variable list, binding list, and consumer list against the commit. Flag anything missing.
2. The Figma-only overrides are applied (MUST-APPLY items from § 4 of the delta).
3. Stateless design system components (kmp-design-system skill — no \`remember\` inside DS components, all state lifted to ViewModel).
4. ColorScheme extension pattern (if extended colors are in use).
5. No hardcoded \`Color(\` remaining in screen consumers that the delta targeted.
6. No existing tests modified (rule 11).
7. No new \`DEV-NNN\` entries introduced (rule 9).

Write the review to \`docs/reviews/dsm-<NNN>-<slug>-code-review.md\` with PASS / FAIL / PASS WITH ISSUES + critical issues + warnings + commendations.

Coordinate with designer-dsm via SendMessage for overlap zones (e.g., a token not applied in code that designer also flags visually — that's a MUST-FIX for both).`,
    run_in_background: true,
    mode: "auto"
})

Agent({
    subagent_type: "designer",
    team_name: "<slug>-dsm-review-team",
    name: "designer-dsm",
    description: "Figma vs Code visual audit for DSM-<NNN>",
    prompt: `Re-audit the <slug> implementation against the Figma source of truth. This is the Phase 6 design audit for the DS Migration track.

Inputs:
- Code delta: \`docs/improvements/DSM-<NNN>-<slug>-code-delta.md\`
- Design cache: \`docs/design-cache/<slug>.md\`
- Figma source: <paste Figma file + node ID for the <slug> region, e.g., https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=309:2 for light-theme>
- Current implementation: \`core/designsystem/\` + touched screen consumers

MANDATORY: Load \`figma:figma-use\` BEFORE any \`mcp__figma__use_figma\` tool call.
MANDATORY: re-read the current file content before flagging any delta item as "not applied" — do not rely on stale reads. (Lesson from Wave 1 LOGIN-ERR-2 false positive.)

## Part 1 — Static delta verification
For each delta item in § 1-4 of the code-delta doc, mark status: APPLIED / PARTIAL / NOT APPLIED with file:line evidence.

## Part 2 — Figma vs Code visual comparison (load kmp-compose-screenshot skill for the full workflow)
For each screen that was touched by the migration, perform a side-by-side visual comparison:

1. **Capture Figma screenshot.** Call \`mcp__figma__get_screenshot\` with the screen's node ID from the design cache. You will see the Figma frame directly.
2. **Read the code screenshot.** Use the Read tool on the corresponding golden PNG under \`androidApp/src/screenshotTestDebug/reference/\`. The Read tool presents PNGs visually — you will see the rendered Compose output.
3. **Compare both images using your own multimodal vision.** Check: layout structure, colors, typography, spacing, component states, content text. You are seeing BOTH images — describe what matches and what diverges.
4. **Document the comparison** in a Figma vs Code table:

| Screen | Theme | Figma node | Code golden | Verdict | Findings |
|---|---|---|---|---|---|
| Login | Light | \`309:91\` | \`LoginScreenLightPreview_...png\` | MATCH / MISMATCH | <specific findings> |

This visual comparison is the primary evidence that the code matches the design intent. Static grep alone cannot catch rendering issues — this is the lesson from DSM-001.

## Part 3 — Automated validation cross-check
Run: \`./gradlew :androidApp:validateDebugScreenshotTest\`
If PASS: the code hasn't drifted from its own golden baseline. If FAIL: something changed — read the HTML diff report.

Output: \`docs/design-cache/<slug>-code-audit.md\` with:
- Summary: X/Y delta items applied, N screens matching, M divergences
- Per-delta-item table (Part 1)
- Figma vs Code visual comparison table (Part 2) — THIS IS THE KEY DELIVERABLE
- Automated validation result (Part 3)
- Verdict: APPLIED / INCOMPLETE

Do NOT edit Figma. Do NOT edit source code.`,
    run_in_background: true,
    mode: "auto"
})
```

## DSM Phase 7 — ACCEPTANCE (single agent, no team)

```
Agent({
    subagent_type: "acceptance-verifier",
    description: "Verify DSM-<NNN> applied",
    prompt: `Verify DSM-<NNN>-<slug> is APPLIED per the DSM acceptance shape in \`.claude/skills/kmp-improvement-pipeline/tracks.md\` § Track B.

Inputs:
- Code delta: \`docs/improvements/DSM-<NNN>-<slug>-code-delta.md\`
- Code review: \`docs/reviews/dsm-<NNN>-<slug>-code-review.md\`
- Design audit: \`docs/design-cache/<slug>-code-audit.md\`

Verify:
1. **Code delta coverage** — every item in § 1 (variables), § 2 (bindings), § 3 (consumers), § 4 (Figma-only overrides) of the code-delta doc is marked APPLIED in both the code review AND the design audit. Cross-reference the two reports.
2. **Figma-only contrast overrides** — explicit PASS/FAIL for each (e.g., \`onSurfaceVariant #5A5A68\` applied in FoldioColors.kt:??; \`onPrimary #0F0F11\` applied).
3. **Pixel delta ≤ threshold** — from the design audit, summarize: total screens, matching, divergent. If any divergences are flagged, list them with severity.
4. **No regression in existing ACs** — sample-verify 3-5 ACs from \`docs/acceptance-criteria/AC-*.md\` that touch design system tokens (e.g., any FoldioTextField-related AC). Cite file:line for each.
5. **Full test suite** — run \`./gradlew :composeApp:allTests\` and include the result.
6. **No new deviations** (hard rule 9). Grep \`docs/deviations/\` diff.

Output: \`docs/reviews/dsm-<NNN>-<slug>-acceptance.md\` with status **APPLIED** or **INCOMPLETE**, per-check table, and verdict.`,
    run_in_background: true,
    mode: "auto"
})
```

---

# Track C — Feature Upgrade

## Upgrade Phase 1 — DELTA (single agent, no team)

```
Agent({
    subagent_type: "spec-analyzer",
    description: "Delta analysis for <feature> upgrade",
    prompt: `Produce an additive delta document for upgrading the <feature> feature with <slug>.

Inputs:
- Upgrade description: <paste the upgrade spec section OR user description inline>
- Existing AC baseline: \`docs/acceptance-criteria/AC-<NNN>-<feature>.md\`
- Current implementation: \`commonMain/<feature>/**\`, \`core/**\` as relevant
- Existing deviations: \`docs/deviations/wave-1-auth-deviations.md\` (cross-reference — does this upgrade close any DEV-NNN?)

Your job: produce an ADDITIVE delta, not a fresh acceptance checklist. The upgrade must preserve every existing AC; the delta documents what's NEW.

Output: \`docs/improvements/UPG-<NNN>-<slug>.md\` with frontmatter:
\`\`\`
---
id: UPG-<NNN>
slug: <slug>
severity: Medium | High | Low
resolves: <comma-separated DEV-NNN list if closing deferrals, else omit>
related_deviations: <adjacent DEV-NNN entries, else omit>
reported_at: <today>
---
\`\`\`

And these sections:
1. **New ACs** — format matches AC-NNN style (UPG-<NNN>-001, UPG-<NNN>-002, ...). Each with description, testable condition, priority (MUST/SHOULD/MAY).
2. **Regression risk list** — existing ACs from AC-<NNN>-<feature>.md that might regress. For each, explain why the upgrade is near it (touches the same ViewModel / endpoint / DS component) and what backward-compat the implementation must preserve.
3. **Agent scope declaration** — which dev agents are needed? Flag explicitly if shared-dev can be idle (pure-presentation upgrade) or designer can be idle (pure-backend upgrade).
4. **Deviation resolution** (if resolves: listed) — for each DEV-NNN, summarize what the upgrade changes to close it. Reference \`deviation-resolution.md\` Step 1.
5. **GAPs** — spec ambiguities as GAP-NNN entries. If any exist, flag for user resolution before Phase 3.

Do NOT propose a fix. Do NOT modify source code. Do NOT create new DEV-NNN entries (hard rule 9).`,
    run_in_background: true,
    mode: "auto"
})
```

## Upgrade Phase 2 — DESIGN (optional, skip for backend-only)

If the upgrade has UI surface, dispatch the designer in audit-then-create mode. Backend-only upgrades skip this phase. Template mirrors `kmp-feature-pipeline/examples/phase-dispatches.md` § Phase 2.

## Upgrade Phase 2.5 — SLICE (team lead, no agent — Upgrade track only)

A cross-layer upgrade is exactly the case that produced 10K-line PRs — slice it before code. Author
`docs/slice-manifests/UPG-<NNN>-<slug>.md` from `docs/templates/slice-manifest.md`, validate it (every AC
in one slice, each ≤400 est LOC / ≤500 hard and compiles standalone, valid linear stack), then
pre-create the branches:

```bash
git checkout main && git pull origin main
git branch feature/upg-<NNN>-s1-<name> main
git branch feature/upg-<NNN>-s2-<name> feature/upg-<NNN>-s1-<name>
# ... one branch per slice, each based on the one it depends on ...
```

Then run Phase 3 below **once per slice, in dependency order** — checkout the slice branch, dispatch the
team, build + size-gate (`scripts/pr-size-check.sh`), open the slice PR (`--base` = parent slice), next slice.
Full mechanism + the `isolation:worktree`-branches-from-`main` caveat: `kmp-feature-pipeline/git-flow.md` §6.
(Bugfix/Hotfix tracks skip this phase — they're single-slice by nature.)

## Upgrade Phase 3 — CODE (full team, MANDATORY TeamCreate)

> **Slice-first:** `git checkout feature/upg-<NNN>-sN-<name>` before dispatching; the team's commits land
> on that branch. Run this team per slice, not once for the whole upgrade.

**Step 1:** Create the team.

```
TeamCreate({
    team_name: "<feature>-upg-<slug>-code-team",
    description: "Phase 3 code team for UPG-<NNN>-<slug>",
    agent_type: "team-lead"
})
```

**Step 2:** Spawn agents in one message. Drop any agent whose scope is idle per the Phase 1 delta doc.

```
Agent({
    subagent_type: "shared-dev",
    team_name: "<feature>-upg-<slug>-code-team",
    name: "shared-dev-upg",
    description: "UPG-<NNN> domain + data layer additions",
    prompt: `Implement the <slug> upgrade for <feature> — domain + data layer + DI.

Inputs:
- Upgrade delta: \`docs/improvements/UPG-<NNN>-<slug>.md\`
- Spec (original): \`docs/spec-sections/<NNN>-<name>-spec.md\`
- Existing AC baseline: \`docs/acceptance-criteria/AC-<NNN>-<feature>.md\`

Your scope per \`kmp-feature-pipeline/scope-boundaries.md\`:
- \`commonMain/<feature>/domain/\` — new types/interfaces
- \`commonMain/<feature>/data/\` — new repository methods, API services, DTOs, mappers
- \`commonMain/<feature>/di/\` — Koin binding updates

**Upgrade-specific rules:**
1. The upgrade is ADDITIVE. Existing ACs in the "Regression risk list" section of the delta doc MUST continue to pass.
2. Do NOT rewrite existing public APIs. Add new methods / types / fields alongside the old ones. If a rewrite is genuinely necessary, STOP and SendMessage the team lead — the work is now bigger than an upgrade.
3. Do NOT modify existing tests (rule 11). Exception: if the delta has \`resolves: DEV-NNN\` and the resolution requires un-ignoring or updating a test that was blocked by that deviation, the change is allowed IN THE SAME COMMIT as the code change, and must be explicitly documented in the commit message.
4. Do NOT introduce new DEV-NNN entries (rule 9).

After your changes, run \`./gradlew :androidApp:assembleDebug :composeApp:allTests\`. The full suite must stay green.

Coordinate with presentation-dev-upg via SendMessage when a shared contract needs to change.`,
    run_in_background: true,
    mode: "auto"
})

Agent({
    subagent_type: "presentation-dev",
    team_name: "<feature>-upg-<slug>-code-team",
    name: "presentation-dev-upg",
    description: "UPG-<NNN> screens + ViewModels",
    prompt: `Implement the <slug> upgrade for <feature> — UI layer.

<... same input context as shared-dev ...>

Your scope per scope-boundaries.md:
- \`core/designsystem/\` (if new DS components needed — usually not for upgrades)
- \`commonMain/<feature>/presentation/\` — screen + ViewModel updates
- \`navigation/\` — new routes if needed

**Upgrade-specific rules (same as shared-dev):**
1. Additive only. Preserve existing screen behavior for users who don't use the new capability.
2. No modification of existing tests unless closing a resolves: deviation.
3. No new DEV-NNN entries.

If shared-dev-upg publishes new domain types, consume them via the Koin graph — do NOT duplicate the type. Use TaskList + SendMessage to coordinate contract changes.

After changes, run \`./gradlew :androidApp:assembleDebug :composeApp:allTests\`.`,
    run_in_background: true,
    mode: "auto"
})
```

Add `android-dev` and `ios-dev` calls in the same message if the upgrade touches platform actuals.

## Upgrade Phase 4 — BUILD + SIZE GATE (team lead, no agent)

```
Bash("./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64 2>&1 | tail -15")
Bash("./scripts/pr-size-check.sh <parent-slice-or-main>...feature/upg-<NNN>-sN-<name>")
```

Build must be green AND the size check must not BLOCK before opening the slice PR (≤400 PASS / 401–500
WARN, both open the PR; >500 BLOCKED → re-slice that manifest row before continuing). (Bugfix/Hotfix:
build only — single-slice, but the size check still applies; a fix that needs 500+ LOC isn't a hotfix.)

## Upgrade Phase 5 — TEST (test team, MANDATORY TeamCreate)

Mirrors `kmp-feature-pipeline/examples/phase-dispatches.md` § Phase 5 — shut down Phase 3 team, `TeamCreate` a test team, spawn `shared-dev-tests` + `presentation-dev-tests` in parallel. The upgrade-specific emphasis: test prompts must include "do NOT modify existing tests — they are a locked baseline; add new test cases alongside them."

## Upgrade Phase 6 — REVIEW (code-reviewer + designer via TeamCreate)

Mirrors `kmp-feature-pipeline/examples/phase-dispatches.md` § Phase 6 with these additions to the code-reviewer prompt:

- "Verify the upgrade is ADDITIVE — scan the diff for modifications to existing public APIs. Flag any rewrites as a fail."
- "Verify no existing tests were modified (rule 11). Exceptions are allowed only if the delta has `resolves: DEV-NNN` and the test was blocked by that deviation."
- "Verify no new DEV-NNN entries introduced (rule 9)."

Drop `designer` for pure-backend upgrades.

## Upgrade Phase 7 — ACCEPTANCE (single agent, no team)

```
Agent({
    subagent_type: "acceptance-verifier",
    description: "Verify UPG-<NNN> upgraded",
    prompt: `Verify UPG-<NNN>-<slug> per the Upgrade track acceptance shape in \`.claude/skills/kmp-improvement-pipeline/tracks.md\` § Track C.

Inputs:
- Upgrade delta: \`docs/improvements/UPG-<NNN>-<slug>.md\`
- Code review: \`docs/reviews/upg-<NNN>-<slug>-code-review.md\`
- Existing AC baseline: \`docs/acceptance-criteria/AC-<NNN>-<feature>.md\`

Verify:
1. **New ACs** — for each UPG-<NNN>-XXX in the delta's "New ACs" section, cite file:line evidence and mark PASS/FAIL/DEFERRED/NOT_TESTABLE_STATICALLY.
2. **Regression check** — for each existing AC in the delta's "Regression risk list", sample-verify it still holds. Cite file:line evidence. Do NOT re-run full AC verification (that would be Phase 1 of a new feature run); just spot-check the at-risk ones.
3. **Deviation resolution** (if resolves: listed in delta frontmatter) — follow \`deviation-resolution.md\` Step 3. Produce a Deviation Resolution section with a RESOLVED / PARTIALLY RESOLVED status and file:line evidence for each previously-deferred AC now passing.
4. **Full test suite** — run \`./gradlew :composeApp:allTests\` and include the result.
5. **No new deviations** (hard rule 9).

Output: \`docs/reviews/upg-<NNN>-<slug>-acceptance.md\` with status **UPGRADED** or **INCOMPLETE**, per-check tables, and verdict. If UPGRADED and \`resolves:\` was declared, remind the team lead to perform the post-merge deviations-doc edit per \`deviation-resolution.md\` Step 4.`,
    run_in_background: true,
    mode: "auto"
})
```

---

# Phase 6c — EXTERNAL REVIEW INTAKE (track-agnostic, single agent)

Applies to **Bugfix (standard)**, **DS Migration**, and **Upgrade** tracks when a PR is open. **Hotfix sub-variant skips Phase 6c entirely** (hard rule 14) — external review comments on a hotfix PR become follow-up tickets, not fix-loop-1b triggers.

Runs as direct team-lead orchestration. The template is identical to `kmp-feature-pipeline/examples/phase-dispatches.md` § Phase 6c — the classifier, deny-list, report format, and decision gates are the same across both pipelines. This section only documents the track-specific deltas.

## Preconditions

- Internal Phase 6 is clean (`code-reviewer` PASS; `designer` APPLIED if the track runs it)
- Internal fix-loop-1 is closed (no pending findings)
- `gh pr view` returns a real PR
- Current track is NOT Hotfix

If any precondition fails, skip to Phase 7 and log the reason.

## Guard + fetch

```
Bash("gh pr view --json number,url,author,state,reviews,comments 2>/dev/null || echo 'NO_PR'")
```

If `NO_PR`, log and skip to Phase 7. Otherwise:

```
Bash("gh api repos/<owner>/<repo>/pulls/<num>/reviews")
Bash("gh api repos/<owner>/<repo>/pulls/<num>/comments")
```

## Classify

Same 4-bucket filter as the feature pipeline. See `kmp-feature-pipeline/examples/phase-dispatches.md` § Phase 6c Step 2 for the bucket table — do NOT duplicate it here; the definition is canonical in the sibling skill.

Track-specific notes:

| Track | Classifier adjustment |
|---|---|
| **Bugfix (standard)** | Add an extra filter: if a finding suggests "also fix this other bug you noticed" (scope expansion), classify as `ambiguous` and escalate — the bugfix is atomic, rule 9 forbids silent scope creep. |
| **DS Migration** | Visual-delta findings from external reviewers are almost always `actionable-critical` (bucket: architecture — design system compliance). Architectural bucket is the natural home for DS violations. |
| **Upgrade** | Regression findings ("this used to work, now it doesn't") are `actionable-critical` bucket `bugs`. Additive-new-AC findings are `actionable-minor` (they're feature requests, not bugs — defer to a follow-up upgrade). |

## Emit report

Write to `docs/reviews/<improvement-slug>-external-review.md`. The report schema matches the feature pipeline's template — same columns, same sections. The ONLY delta is the filename uses the improvement slug convention:

- Bugfix: `docs/reviews/bug-<NNN>-<slug>-external-review.md`
- DSM: `docs/reviews/dsm-<NNN>-<slug>-external-review.md`
- Upgrade: `docs/reviews/upg-<NNN>-<slug>-external-review.md`

## Decision gate

- `actionable-critical > 0` → dispatch Phase 6d (fix loop 1b). See `examples/fix-loops.md` § Fix loop 1b.
- `actionable-critical == 0 AND ambiguous == 0` → proceed to Phase 7.
- `ambiguous > 0` → STOP. Post PR comment, tag the PR author (for improvements this is usually the person who filed the bug / requested the upgrade), wait for human clarification, re-run Phase 6c.

---

## Between phases: cleanup

After any phase that used `TeamCreate`, run the cleanup protocol from `kmp-feature-pipeline/git-flow.md` § 3. Minimum:

```
Bash("git worktree prune && git worktree list && git branch | grep worktree-agent || echo 'clean'")
```

If you see orphan branches, investigate before deleting.

## Single-agent phases don't need cleanup

Bugfix Phase 3 (single dev agent), DSM Phase 3 (presentation-dev solo), Bugfix Phase 6 (code-reviewer solo), all Phase 7s — these don't create worktree state and don't need cleanup. Skip the cleanup step when no `TeamCreate` was involved.
