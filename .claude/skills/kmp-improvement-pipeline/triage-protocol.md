# Triage protocol

How to triage a bug report in Bugfix track Phase 1. The output is a triage document at `docs/improvements/BUG-<NNN>-<slug>.md` — not a fresh acceptance checklist. Its job is to answer three questions before any code is touched:

1. **Is the bug real?** (reproduction confirmed, classified)
2. **What does it cost?** (severity, affected ACs, user impact)
3. **Who fixes it?** (root-cause layer, single-agent fix scope, regression test plan)

This file describes the template and the decision trees. `spec-analyzer` runs Phase 1 solo with only Read/Grep/Glob tools — the triage report is evidence-based, not speculative.

## Severity taxonomy

| Severity | Definition | Examples | Triggers |
|---|---|---|---|
| **P0** | Prod is down, data loss, security breach, active user impact on authentication/payments/core flow | Token-refresh loop crashes app; credentials leak to logs; Register never completes | Hotfix sub-variant (see `examples/fix-loops.md`) |
| **P1** | Major functional regression, core feature broken for many users, workaround exists but painful | Login fails for 20%+ of users; offline indicator stuck visible; search returns empty for valid queries | Standard Bugfix, top of queue |
| **P2** | Minor functional bug or UX defect affecting specific flows | Error banner shows generic text instead of spec-required message; keyboard doesn't dismiss on submit | Standard Bugfix, normal queue |
| **P3** | Cosmetic or edge case bug, low user impact | Padding 2dp off from Figma; icon tint slightly wrong in one screen | Standard Bugfix or deferral — evaluate cost vs value |

**P0 is rare.** Default assumption: a bug is P1 or P2 unless the reporter explicitly describes active data loss, security impact, or a total-outage class failure. Mis-classifying a P2 as P0 misuses the Hotfix sub-variant.

## Classification decision tree

Every bug gets one of four classifications. The triage report must declare one.

```
Does the spec explicitly cover this behavior?
├─ NO — spec is silent
│  └─ AMBIGUOUS
│     → Log a GAP-NNN in the triage doc, flag for spec update, escalate to user
│     → Do NOT proceed to Phase 3 until the user clarifies intent
│
└─ YES — the spec has a position
   ├─ Does the current code implement what the spec says?
   │  ├─ YES — current code matches spec
   │  │  └─ INTENDED BEHAVIOR
   │  │     → The report is wrong. The spec says the current behavior is correct.
   │  │     → Close the triage with "NOT A BUG" + link to the spec line.
   │  │     → Consider whether the spec itself should change (that's an Upgrade, not a Bugfix).
   │  │
   │  └─ NO — code diverges from spec
   │     └─ Did this code used to match the spec?
   │        ├─ YES — it used to work, something changed
   │        │  └─ REGRESSION
   │        │     → Highest urgency. Something landed that broke working behavior.
   │        │     → Find the breaking commit (git blame / bisect) — include it in the triage doc.
   │        │
   │        └─ NO — the code never matched the spec
   │           └─ SPEC VIOLATION
   │              → Latent bug. The behavior was always wrong but nobody noticed.
   │              → Less urgent than a regression but still a real bug.
```

Include the classification verbatim in the triage report's frontmatter as `classification: REGRESSION | SPEC_VIOLATION | INTENDED | AMBIGUOUS`.

## Deviation cross-reference checklist

Before finalizing the triage report, cross-reference `docs/deviations/wave-1-auth-deviations.md` (and any future deviations docs) for matches:

1. **Grep the deviations doc for the affected file(s) / symbol(s).** If a match exists, read the full entry.
2. **Is this bug the thing the deviation documented?**
   - YES → the bug is a **known deferral**. Decide:
     - If the deferral is still valid (the cost/value calculus hasn't changed), close the triage with "known deferral — see `DEV-NNN`" and link back.
     - If the cost has now exceeded the value (user impact is higher than the deferral estimated), **escalate to user** with a proposal to promote the deferral to a fix. This becomes an Upgrade track run (it's closing a `DEV-NNN`), not a standard Bugfix.
   - NO → proceed with the Bugfix track, but note in the triage report which adjacent deviations exist so the fix doesn't accidentally make them worse.
3. **Is this bug worse than the deviation described?** If the deferral said "cosmetic" and the bug says "crashes", escalate — the deferral's assumptions were wrong and need revisiting.

## Triage report template

The `spec-analyzer` agent writes to `docs/improvements/BUG-<NNN>-<slug>.md` using this format. `<NNN>` is the next monotonically-increasing bug number (check `docs/improvements/README.md` index).

```markdown
---
id: BUG-<NNN>
slug: <kebab-case-slug>
severity: P0 | P1 | P2 | P3
classification: REGRESSION | SPEC_VIOLATION | INTENDED | AMBIGUOUS
resolves: <optional — DEV-NNN if this bug is promoting a deferral>
related_deviations: <optional — DEV-NNN entries adjacent to the bug>
reported_by: <user / automated test / monitoring / etc.>
reported_at: YYYY-MM-DD
---

# BUG-<NNN>: <one-line title>

## Reproduction

1. Step 1 (numbered, deterministic)
2. Step 2
3. Observed: <what happens>
4. Expected: <what the spec says should happen>

## Environment

- Platform: Android / iOS / both
- Build: <sha or version>
- State: <fresh install / logged-in / offline / etc>
- User segment: <which users are affected — all, 20%, only P0 auth users, etc>

## Root-cause hypothesis

<1-2 paragraphs explaining where the spec-analyzer believes the bug lives. Cite file:line evidence from Grep/Read. If the classification is REGRESSION, include the breaking commit sha if identifiable via `git log` / `git blame`.>

## Classification: <REGRESSION | SPEC_VIOLATION | INTENDED | AMBIGUOUS>

- **Spec source:** `docs/spec-sections/<NNN>-<name>-spec.md` § <section>
- **Current implementation:** `<file:line>` — <one-line description of what the code does>
- **Why this is a <classification>:** <one paragraph reasoning>

## Related deviations

- **<DEV-NNN>** (if any) — <status: known deferral that matches / adjacent / none> — <one-line link back>

## Affected ACs

| AC ID | Spec source | Relationship |
|---|---|---|
| AC-NNN-XXX | `docs/acceptance-criteria/AC-NNN-<name>.md` | Must not regress after fix |
| AC-NNN-YYY | ... | Bug is this AC failing today — fix makes it PASS |

## Proposed fix scope

- **Root-cause layer:** domain / data / presentation / platform-android / platform-ios / design-system
- **Owning agent:** `shared-dev` | `presentation-dev` | `android-dev` | `ios-dev`
- **Strategy (1-2 sentences):** <what the fix agent should actually do — file + high-level change>
- **Multi-agent needed?** NO (default) / YES (only if cross-layer — flag explicitly with rationale)

## Regression test plan

- **Test file:** `commonTest/.../<feature>/<Something>Test.kt` (new) OR `<existing test file>` (append a new test case)
- **Test name:** `<descriptive — e.g., "login with empty email does not crash">`
- **Failing condition (pre-fix):** the test must fail at <assertion> — include the assertion that would trip
- **Passing condition (post-fix):** the same assertion passes after the fix

## Classification: NOT A BUG (only if INTENDED)

<If classification is INTENDED, close here with:>
- Spec says the current behavior is correct: `<spec-section:line>`
- Recommendation: reject the report, OR promote to an Upgrade if the spec itself should change

## Escalation (only if AMBIGUOUS)

<If classification is AMBIGUOUS:>
- **GAP-NNN** — <question the user must answer before the fix can proceed>
- **What's blocked:** Phase 3 cannot dispatch until the user confirms intent
```

## What NOT to put in a triage report

- **Speculative root causes** without file:line evidence. If `spec-analyzer` can't find the code, the report says "root cause not located in static analysis — recommend adding logging to reproduce" — not a guess.
- **A fix.** The triage doesn't write code. It proposes the scope and hands off to a dev agent in Phase 3.
- **Deferral recommendations.** If the triage concludes "this should be deferred," that's escalation-to-user, not a self-approved deviation. Rule 9 forbids creating new `DEV-NNN` entries without explicit user approval.
- **Multiple bugs bundled together.** Each bug gets its own triage report and its own `BUG-NNN`. If the user reports three bugs in one message, split them into three reports (spec-analyzer can do this in one dispatch).

## When to abort triage early

- **NOT REPRODUCIBLE:** If the spec-analyzer can't locate the code path or can't confirm the reproduction is deterministic, write "NOT REPRODUCIBLE — need additional info" in the triage doc and escalate to the user with specific questions. Do NOT proceed to Phase 3 on a bug you can't reproduce.
- **ALREADY FIXED:** Grep the git log since the reported date. If a commit between the report and now already addressed the root cause, the bug is closed — write "ALREADY FIXED in `<sha>`" and close.
- **KNOWN DEFERRAL WITHOUT ESCALATION TRIGGER:** If the bug matches a `DEV-NNN` entry whose cost/value is unchanged, close with "known deferral — see DEV-NNN" and do not proceed. Bugfix pipeline stops here.
