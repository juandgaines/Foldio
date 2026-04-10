# Fix loops

How to handle findings from Phase 6 (REVIEW) and Phase 7 (ACCEPTANCE) without collapsing the pipeline's discipline. The goal: every finding either becomes a targeted fix re-dispatched to the dev team, a documented deferral in the deviations doc, or a rejected false positive.

## Two distinct fix loops

| Loop | Trigger | Runs after | Re-dispatches |
|---|---|---|---|
| **Fix loop 1** | Phase 6 review findings (code-reviewer or designer) | Phase 6 | Phase 3 dev team (one or more specific agents) |
| **Fix loop 2** | Phase 7 acceptance gaps (AC-NNN not satisfied) | Phase 7 | Phase 3 dev team |

After any fix loop, the pipeline **resumes from the phase that fed into the loop**, not from the start:

- Fix loop 1 → re-run Phase 4 (build) → Phase 5 (tests) → Phase 6 (re-review) → if clean, Phase 7
- Fix loop 2 → re-run Phase 4 (build) → Phase 5 (tests) → Phase 7 (re-accept) — skip Phase 6 re-review unless the fix touched files the reviewers already cleared

## Triage: fix, defer, or reject?

Every finding falls into one of three buckets. Decide before re-dispatching anything.

### Fix (most common)

Re-dispatch the relevant dev agent(s) with a surgical scope. Default assumption for any finding that is:
- MUST severity from reviewers
- FAIL from acceptance-verifier
- A real code/security bug
- A visual divergence from Figma without a documented reason

### Defer to deviations doc

Valid choices when:
- The proper fix requires an architectural change that's out of scope for this unit of work (e.g., "parse server error body `details` requires converting `DataError.Remote` from enum to sealed class — do that in Wave N+1")
- Product decision pending (e.g., "Forgot Password horizontal padding: Figma says 48dp, matches neither Login nor visual siblings — escalate to PM")
- The current behavior is secure/correct; only the UX message differs
- SHOULD or NICE severity where the cost exceeds the value

Deferred findings **must** be written to `docs/deviations/<feature>-deviations.md` with a `DEV-NNN` ID, affected ACs, severity, current-behavior description, and proper-fix plan. The `acceptance-verifier` references these IDs when marking criteria DEFERRED so the traceability chain stays intact.

### Reject as false positive

Sometimes a reviewer or acceptance agent is wrong. The most common causes:
- **Stale read**: the agent read an older version of the file before the fix landed. Re-verify by reading the current file yourself. This happened in Wave 1 (designer's LOGIN-ERR-2 finding — the VM already set `passwordError` on credential failures; the agent was looking at a pre-fix snapshot).
- **Misunderstood spec**: the agent applied a rule from the wrong spec section or missed a cross-cutting requirement that supersedes it.
- **Known deferred finding**: the agent flagged something already documented in the deviations doc as a known deferral.

When you reject a finding, **always** do two things:
1. Read the current source to confirm the finding is wrong — don't reject on gut feel.
2. `SendMessage` the agent a short correction so their memory captures the lesson. Example: "Your LOGIN-ERR-2 finding was a false positive — LoginViewModel.kt:148-156 already sets both `inlineError` AND `passwordError`. Always re-read the latest file content before flagging a remaining issue." The agent will update its `.claude/agent-memory/` accordingly.

---

## Fix loop 1: re-dispatch after review findings

### Pattern A: single-agent fix (most common)

When all findings land in one agent's scope (e.g., only `presentation-dev` touched the files that have issues):

```
// Shut down the review team (Phase 6) first
SendMessage({to: "code-reviewer-phase6", message: {type: "shutdown_request", reason: "Phase 6 complete, starting fix loop 1"}})
SendMessage({to: "designer-phase6", message: {type: "shutdown_request", reason: "Phase 6 complete, starting fix loop 1"}})

// Wait for teammate_terminated, then dispatch a solo fix agent (no TeamCreate for 1 agent)
Agent({
    subagent_type: "presentation-dev",
    name: "presentation-dev-fixloop1",
    description: "Fix Phase 6 review findings for <feature>",
    prompt: `Fix loop 1 for <feature>. Apply these findings from the Phase 6 review:

From code-reviewer (docs/reviews/<feature>-code-review.md):
- CRIT-001: <exact file:line + required change>
- WARN-002: <exact file:line + required change>

From designer (docs/design-cache/<feature>-pixel-delta-reaudit.md):
- LOGIN-FORGOT-1: <exact delta>
- REG-CTA-2: <exact delta>

Do NOT touch any other files. After applying the fixes:
1. Run \`./gradlew :androidApp:assembleDebug\`
2. Run \`./gradlew :composeApp:allTests\`
3. Report back with a summary of what was changed per finding.`,
    run_in_background: true,
    mode: "auto"
})
```

### Pattern B: multi-agent fix (findings span multiple scopes)

If findings span `shared-dev` + `presentation-dev` + `android-dev`, re-create the CODE team and re-dispatch each relevant agent with its own scoped prompt. This is rare but happens for cross-cutting reviews (e.g., "the Result type needs another variant AND the UI needs to render it AND the Android platform module needs a new binding").

```
TeamCreate({team_name: "<feature>-fixloop1-team", description: "Fix loop 1 for <feature>", agent_type: "team-lead"})

// Then spawn each dev agent in parallel in one message, each with a surgical scoped prompt citing the specific findings it owns.
```

### After the fix agents finish

1. Run `./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64 :composeApp:allTests`
2. Re-run **only** the review phases whose findings were in scope. If code-reviewer had findings, re-run code-reviewer. If designer had findings, re-run designer. If both, re-dispatch the Phase 6 review team.
3. If the re-review is clean → proceed to Phase 7.
4. If the re-review has NEW findings → start fix loop 1 again (max 2 iterations before escalating to the user — endless loops usually mean a misunderstanding about scope or intent).

---

## Fix loop 2: re-dispatch after acceptance gaps

Phase 7 fails less often because Phase 6 catches most issues. When it does fail, the findings are usually:

1. **Missing coverage** — a criterion that requires code that doesn't exist yet (fix: add it)
2. **Incorrect behavior** — code exists but violates the criterion (fix: correct it)
3. **Runtime-only criterion** — flagged as FAIL when it should be NOT_TESTABLE_STATICALLY (fix: update the acceptance report; it's an agent-side mistake)

### Pattern

```
Agent({
    subagent_type: "<shared-dev | presentation-dev | ...>",
    name: "<agent>-fixloop2",
    description: "Fix acceptance gaps for <feature>",
    prompt: `Fix loop 2 for <feature>. Address these failing criteria from docs/reviews/<feature>-acceptance-verification.md:

AC-<NNN>-XXX: <description>
- Current state: <what the acceptance-verifier observed>
- Expected: <what the spec requires>
- Suggested fix: <specific file + approach>

AC-<NNN>-YYY: <description>
- ...

After applying the fixes, run build + tests, then report what changed per criterion. Do NOT touch files outside the scope of these criteria.`,
    run_in_background: true,
    mode: "auto"
})
```

### After the fix

1. Run build + tests.
2. **Re-run acceptance-verifier only** — don't re-run Phase 6 review unless the fix touched files the reviewers already cleared (in which case, re-run them too).
3. If acceptance is clean → the unit of work is done, proceed to cleanup + PR.

---

## The "finding vs deviation" decision

Use this flowchart to triage each finding:

```
Is the finding real?
├─ NO (stale read / misunderstood spec) → REJECT, SendMessage correction to the agent
└─ YES
   ├─ Can the dev team fix it in ≤ 1 iteration?
   │  ├─ YES → FIX (re-dispatch)
   │  └─ NO → Is the current behavior safe / correct?
   │          ├─ YES (only UX / cosmetic / optimization) → DEFER (DEV-NNN entry)
   │          └─ NO (security / data loss / broken feature) → ESCALATE to user
   └─ Is it a SHOULD or NICE severity?
      ├─ NICE → DEFER by default unless the user asks for it
      └─ SHOULD → evaluate cost vs value, lean toward FIX
```

## Re-verification protocol

After any fix loop, run this sequence in order — skipping any step invalidates the loop:

```bash
# 1. Verify the working tree compiles
./gradlew :androidApp:assembleDebug
./gradlew :composeApp:compileKotlinIosSimulatorArm64

# 2. Verify the test suite still passes (regressions are common after fixes)
./gradlew :composeApp:allTests

# 3. Re-run ONLY the review phase that had the findings
#    - If code-reviewer flagged it: re-dispatch code-reviewer
#    - If designer flagged it: re-dispatch designer
#    - If acceptance-verifier flagged it: re-dispatch acceptance-verifier
#    - If multiple: re-dispatch the relevant team

# 4. If the re-review is clean, proceed.
#    If the re-review finds NEW issues (rare but happens), loop again — but
#    after 2 iterations on the same set of findings, escalate to the user.
```

## Stopping condition — when to give up and ask

- **2 iterations on the same finding**: something is misunderstood. Stop and ask the user to clarify scope or intent.
- **Fix agent reports "can't do this without breaking X"**: the finding requires a bigger architectural change. Convert to a deferral with a proper-fix plan.
- **Reviewer keeps re-flagging a finding the fix agent claims to have addressed**: usually a stale-read problem on the reviewer side. Read the file yourself to decide which one is right.
- **Acceptance-verifier disagrees with code-reviewer**: the two are looking at the same code from different angles. Read both reports + the code, then decide as team lead. Don't let them ping-pong.

Endless fix loops waste more time than the original fix would have. Have a low tolerance for iteration count (2 max) and escalate early.
