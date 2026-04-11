# Fix loops

Per-track fix-loop behavior for the improvement pipeline. The feature pipeline has a three-loop model (Phase 6 internal findings → fix → re-review; Phase 6c external findings → fix → re-review; Phase 7 gaps → fix → re-verify). Improvement work mostly inherits that model — with these deltas:

- **Hotfix sub-variant skips fix-loop-1 AND fix-loop-1b entirely** (and degrades Phase 6 to a smoke check, skips Phase 6c altogether). Rationale below.
- **DS Migration requires the designer-peer in fix-loop-1 re-review** — the designer's pixel audit is the whole point of Phase 6 for DSM, and re-running without it defeats the purpose.
- **Upgrade fix-loop-2 may trigger on regression failure** (an existing AC broke, not a new AC), which is a different finding shape than the feature pipeline encounters.
- **Fix-loop-1b (external PR reviews) uses the same Pattern C as the feature pipeline** — bucketed parallel dispatch to the dev team, 1 retry after code-reviewer verification, with per-track scope adjustments (see below).

For the general triage + stopping-condition logic, read `kmp-feature-pipeline/examples/fix-loops.md` first — this file only documents the deltas.

## Fix loop 1 (Phase 6 → re-dispatch → re-review)

### Bugfix standard track

Same pattern as the feature pipeline. Shut down the review agents (if any were on a team), re-dispatch the dev agent solo with a surgical scope listing the findings, rebuild + retest, re-run the review phase that had findings. Max 2 iterations before escalation.

Single-agent fix template (most common — the bug was in one layer):

```
Agent({
    subagent_type: "<same agent that did Phase 3>",
    name: "<agent>-bugfix-fixloop1",
    description: "Fix loop 1 for BUG-<NNN>",
    prompt: `Fix loop 1 for BUG-<NNN>-<slug>. Apply these findings from the Phase 6 code review:

From code-reviewer (docs/reviews/bug-<NNN>-<slug>-code-review.md):
- CRIT-001: <exact file:line + required change>
- WARN-002: <exact file:line + required change>

Do NOT touch any files outside the scope of these findings. Do NOT modify the regression test unless a finding explicitly asks you to — the test is a locked baseline.

After applying the fixes:
1. Run \`./gradlew :androidApp:assembleDebug :composeApp:allTests\`
2. Report files touched + summary of change per finding.

Rule 9 reminder: do not introduce new DEV-NNN entries.`,
    run_in_background: true,
    mode: "auto"
})
```

### Bugfix Hotfix sub-variant — fix-loop-1 SKIPPED

**This is the critical delta.** Hotfix Phase 6 is degraded from a fix-loop-triggering review to a **smoke check**. The code-reviewer runs with one of two outcomes:

- **PASS** — proceed to Phase 7 immediately. Any WARN or NOTE severity findings become follow-up bugfix tickets, **not** fix-loop-1 triggers.
- **BLOCK** — the review found a CRITICAL issue (architecture violation, security hole, correctness bug in the fix itself). The hotfix is aborted and escalated to the user. You do NOT start a fix-loop-1 pass in hotfix mode — the hotfix is wrong, scope it again from triage.

Rationale: a hotfix is a surgical P0 fix under time pressure. The full fix-loop-1 ceremony (shutdown reviewers → dispatch fix → rebuild → retest → re-review) takes as long as the original fix did. For non-critical reviewer findings, filing a follow-up ticket is strictly faster and achieves the same quality outcome. For critical findings, the hotfix was scoped wrong and looping on it just compounds the mistake.

**Fix-loop-2 still runs for hotfixes.** Acceptance gaps on a hotfix mean the fix doesn't actually close the bug, which is always fatal — you cannot ship a hotfix that doesn't fix the thing. See the Upgrade track fix-loop-2 pattern below; the mechanics are the same.

### DS Migration — designer peer is mandatory in re-review

DSM Phase 6 is the only place the `designer` agent participates in DS Migration track (Phase 2 was skipped, designer did Phase 1 audit solo, Phase 3 was `presentation-dev` solo). If the review team finds issues and fix-loop-1 triggers, the re-review **must** include the designer alongside the code-reviewer — the designer's pixel audit is how we know the migration was applied correctly.

The pattern: after the fix agent finishes (usually `presentation-dev` solo, no `TeamCreate`), re-spawn the Phase 6 review team via `TeamCreate` with both `code-reviewer-dsm` and `designer-dsm`. Do NOT skip the designer to save a turn; the design audit is the whole point of DSM Phase 6.

```
// After fix agent reports done...
TeamCreate({
    team_name: "<slug>-dsm-rereview-team",
    description: "Fix loop 1 re-review for DSM-<NNN>-<slug>",
    agent_type: "team-lead"
})

// Both agents in one message, same prompts as Phase 6 but with the fix-loop context:
Agent({
    subagent_type: "code-reviewer",
    team_name: "<slug>-dsm-rereview-team",
    name: "code-reviewer-dsm-rereview",
    description: "Re-review DSM-<NNN> after fix loop 1",
    prompt: `Re-review DSM-<NNN>-<slug> after fix loop 1.

Original review: docs/reviews/dsm-<NNN>-<slug>-code-review.md
Findings addressed by fix loop 1: <list CRIT/WARN IDs>
Fix agent report: <paste the fix agent's report>

Verify each addressed finding is actually fixed. Read the current file content before marking anything "still not fixed" (Wave-1 LOGIN-ERR-2 stale-read lesson). If new issues appeared, flag them but don't scope-creep — fix loop is for the listed findings only.

Output: docs/reviews/dsm-<NNN>-<slug>-code-review-fixloop1.md with status and per-finding table.`,
    ...
})

Agent({
    subagent_type: "designer",
    team_name: "<slug>-dsm-rereview-team",
    name: "designer-dsm-rereview",
    description: "Re-audit DSM-<NNN> pixels after fix loop 1",
    prompt: `Re-audit DSM-<NNN>-<slug> Figma-vs-code after fix loop 1.

Original audit: docs/design-cache/<slug>-code-audit.md
Findings addressed: <list delta item IDs>

MANDATORY: Load figma:figma-use before any mcp__figma__use_figma call.
MANDATORY: re-read current file content before marking any delta item "still not applied".

For each previously-failing delta item, mark status: FIXED / PARTIAL / NOT FIXED. Output: docs/design-cache/<slug>-code-audit-fixloop1.md.`,
    ...
})
```

### Upgrade track

Same pattern as feature pipeline. No improvement-specific deltas for Phase 6 fix-loop on Upgrade — read the feature pipeline's `examples/fix-loops.md` § Fix loop 1.

---

## Fix loop 1b (Phase 6c external review → re-dispatch → verify → re-review internal)

Introduced by Phase 6c (external review intake). The mechanics, Pattern C dispatch template, preconditions, and 1-retry cap all live in `kmp-feature-pipeline/examples/fix-loops.md` § Pattern C — the template is canonical there and applies to improvement runs without modification. This section only documents the track-specific deltas.

### Bugfix standard track

Fix-loop-1b applies normally. Additional rules:

1. **Rule 10 reminder — the regression test is sacred.** The external-review fix must NOT modify or skip the regression test that landed in Phase 3. If an EXT-<NNN> finding asks you to "also fix the test" or "update the assertion", classify it as `actionable-minor` and drop it — the test captures the bug's contract, changing it would un-fix the bug.
2. **Rule 9 reminder — no new deferrals.** An external reviewer comment saying "this is a known issue, defer it to DEV-NNN" is classified as `ambiguous` and escalated to the team lead, not silently deferred.
3. **Scope guard.** External reviewers often see a bugfix PR and suggest "while you're here, also fix X." The classifier MUST treat these as `ambiguous` and escalate — bugfixes are atomic by rule 9, and scope expansion via external review is the exact failure mode rule 9 prevents.

### Bugfix Hotfix sub-variant — fix-loop-1b SKIPPED

**This is a hard rule.** Hotfix Phase 6c is **never run** (rule 14). There is no fix-loop-1b for hotfixes. External review comments that arrive AFTER the hotfix merge become **follow-up bugfix tickets**, filed in `docs/improvements/` as normal BUG-<NNN> entries. The hotfix ships without waiting for the external review cycle.

Rationale: the Hotfix variant exists to ship P0/security fixes under time pressure. Waiting for GitHub Copilot (~2 min) + humans (async) before merging defeats the compression. The internal Phase 6 smoke check plus Phase 7 acceptance gate is the full ceremony a hotfix gets; external review is a post-merge safety net, not a gate.

If an external reviewer flags a CRITICAL issue on a hotfix PR POST-merge (e.g., "this hotfix itself introduces a security hole"), the team lead files an immediate new hotfix ticket — do NOT retroactively run Phase 6c / 6d on the merged PR.

### DS Migration — code-reviewer + designer BOTH verify fix-loop-1b

When Phase 6c for a DSM run produces actionable-critical external findings, the Pattern C retry must re-run BOTH `code-reviewer-fixloop1b-verify` AND `designer-dsm-fixloop1b-verify` via `TeamCreate`. The designer peer is still mandatory — external reviewers may have caught a visual divergence the internal designer missed, and we verify the fix with both agents to prevent a new divergence from slipping through.

```
TeamCreate({
    team_name: "<slug>-dsm-fixloop1b-verify-team",
    description: "Fix loop 1b verification for DSM-<NNN>-<slug>",
    agent_type: "team-lead"
})

// Both agents in one message — same prompts as the DSM Phase 6 template but scoped to the fix-loop-1b diff.
```

All other mechanics (Pattern C bucket dispatch, hard deny-list, 1-retry cap) match the feature pipeline template.

### Upgrade track

Same pattern as feature pipeline's Pattern C, with one addition: **external reviewers often flag regression suggestions** ("this existing behavior breaks after your upgrade"). Classify these as `actionable-critical` bucket `bugs` and bucket them to the dev agent whose scope owns the regression (usually the same agent that made the upgrade change). The classifier prompt should explicitly watch for language like "used to work", "broken by this change", "regression".

---

## Fix loop 2 (Phase 7 → re-dispatch → re-verify)

### Bugfix standard track

Same as feature pipeline. Acceptance gaps are rare because Phase 6 catches most issues. When they happen, re-dispatch the dev agent with a scoped prompt citing the failing AC, rebuild + retest, re-run `acceptance-verifier`. Max 2 iterations.

### Bugfix Hotfix sub-variant

**Fix-loop-2 runs.** This is the one loop hotfixes keep — if the fix doesn't actually close the bug, the hotfix is wrong and must be corrected before shipping. The mechanics are identical to the standard Bugfix fix-loop-2.

### DS Migration

Same as feature pipeline. DSM Phase 7 acceptance failures usually mean a delta item was missed in Phase 3 — re-dispatch `presentation-dev` to apply the missing item, re-run acceptance.

### Upgrade track — regression failure is a first-class fix-loop-2 trigger

Upgrade Phase 7 can fail for a reason the feature pipeline never encounters: **an existing AC regressed even though the new ACs pass**. The `acceptance-verifier` checks both the new ACs (additive) and the regression risk list (baseline preservation), so a failure here means the upgrade broke working behavior.

When that happens, the fix-loop-2 prompt must be explicit about preserving the new-AC code while fixing the regression:

```
Agent({
    subagent_type: "<shared-dev | presentation-dev>",
    name: "<agent>-upg-fixloop2",
    description: "Fix regression in UPG-<NNN>",
    prompt: `Fix loop 2 for UPG-<NNN>-<slug>. An EXISTING AC regressed after the upgrade, even though the new ACs pass.

Failing existing ACs (from docs/reviews/upg-<NNN>-<slug>-acceptance.md):
- AC-NNN-XXX: <description of what used to work>
  - Current state: <what the acceptance-verifier observed — how it broke>
  - Expected: <what the spec / baseline requires>

Your job: fix the regression WITHOUT removing or weakening the new-AC code you added.

Constraints:
1. Do NOT revert the upgrade code. The new ACs must still pass after your fix.
2. Do NOT modify existing tests to make them pass (rule 11). If an existing test is now failing, you broke something — the test is correct.
3. Identify the specific interaction between the upgrade and the existing behavior that's breaking. Usually this is a branching issue: a new code path you added is shadowing or short-circuiting the old one.
4. If the new ACs and the existing ACs are genuinely incompatible (the upgrade and the baseline cannot both hold), STOP and escalate — the upgrade needs a redesign, not a fix-loop.

After your fix, run \`./gradlew :composeApp:allTests\` and report: which existing ACs are now passing again, and confirmation that the new ACs still pass.`,
    run_in_background: true,
    mode: "auto"
})
```

After the fix agent reports done, re-run `acceptance-verifier` solo — do NOT re-run Phase 6 unless the fix touched files the reviewers already cleared.

---

## Triage: fix, defer, or reject (improvement-specific)

The general triage logic from `kmp-feature-pipeline/examples/fix-loops.md` § Triage applies. Improvement work adds one wrinkle:

**Improvement runs must NOT defer findings by creating new `DEV-NNN` entries (hard rule 9).** In the feature pipeline, deferring to a deviations doc is a valid triage outcome. In improvement work, it is NOT — every finding must be either fixed, rejected as false positive, or escalated to the user.

If a finding genuinely can't be fixed within the improvement's scope, the options are:

1. **Expand the improvement's scope** — continue the fix-loop with a broader prompt covering the new issue. The upgrade gets bigger, but it stays coherent.
2. **Escalate to the user** — the finding exceeds what the improvement can reasonably cover. The user decides whether to scope up the current run, ship what's done and file a follow-up, or abort.
3. **Explicit user approval for a new `DEV-NNN`** — only if the user says "yes, add it to deviations, we'll fix it later." The team lead documents the approval in the commit message and the new deviation entry references the approval source.

**Silent deferral via a new `DEV-NNN` entry is a hard rule 9 violation and must be rejected at any phase.**

## Stopping conditions

Same as the feature pipeline:
- 2 iterations on the same finding → escalate
- Fix agent says "can't without breaking X" → convert to escalation (never silent deferral)
- Reviewer keeps re-flagging after fix agent claims done → team lead reads the file and decides which is right (stale read is the most common cause)
- Acceptance and code-reviewer disagree → team lead reads both reports + the code and decides

Improvement-specific addition:
- **Fix-loop-2 regression failure that persists after 2 iterations** → the upgrade is architecturally incompatible with the existing baseline. Escalate and consider whether the work should become a net-new feature (`kmp-feature-pipeline`) with a migration plan instead of an additive upgrade.
