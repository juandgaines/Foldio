# Team protocol

How to use `TeamCreate`, `Agent`, `SendMessage`, and `TaskList` together so parallel agents actually behave as a team instead of isolated siblings. This file is required reading before Phase 3 (CODE), Phase 5 (TEST), and Phase 6 (REVIEW).

## Why teams matter

Without `TeamCreate`, agents spawned via `Agent` are **siblings**:
- Each agent inherits a snapshot of the parent's context at spawn time
- After spawn, they do NOT see each other's writes, tool calls, or messages
- They can only coordinate through the parent (you) as a message bus
- The user is paying for parallelism but only getting isolation

With `TeamCreate` + `team_name` on each `Agent` call, the agents become **teammates**:
- They share a team task list at `~/.claude/tasks/<team-name>/`
- They can `SendMessage({to: "other-teammate-name", ...})` directly
- Peer DM summaries appear in their idle notifications (visibility without copy-paste)
- Task ownership transfers work via `TaskUpdate({owner: "..."})`
- The shared context makes collision-free parallel work possible

## Environment check

Before the first `TeamCreate` of a session, verify:

```bash
env | grep CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS
# Expected: CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS=1
```

If this is missing from the shell that launched Claude, the team feature is silently disabled and everything falls back to sibling mode. Tell the user to export the variable and restart Claude — don't try to work around it.

## The 3-step dispatch pattern

Every Phase 3 / 5 / 6 dispatch follows the same 3 steps. Skipping any of them breaks the team semantics.

### Step 1 — Create the team

```
TeamCreate({
    team_name: "<unit-of-work>-<phase>-team",   // e.g. "wave1-auth-code-team", "login-screen-test-team"
    description: "Phase N team for <unit-of-work>: <one-sentence purpose>",
    agent_type: "team-lead"                      // you are the lead
})
```

The response contains the team file path (`~/.claude/teams/<team-name>/config.json`) and confirms the lead agent ID. After this call, the task list context switches to the team's task list — your previous pipeline tasks will disappear from `TaskList` until you switch back.

### Step 2 — Spawn all agents in ONE message

Send all `Agent` tool calls for the phase in a single assistant message (multiple `Agent` blocks in one response, not multiple responses). Each agent call MUST include `team_name` matching the team you just created:

```
Agent({
    name: "shared-dev-code",
    subagent_type: "shared-dev",
    team_name: "<same-team-name>",
    description: "...",
    prompt: "...",
    run_in_background: true,
    mode: "auto"
})

Agent({
    name: "presentation-dev-code",
    subagent_type: "presentation-dev",
    team_name: "<same-team-name>",
    ...
})

Agent({ ... android-dev ... })
Agent({ ... ios-dev ... })
```

**Important naming:** give each agent a distinct `name` (e.g., `shared-dev-code`, `shared-dev-tests` — NOT both `shared-dev`). The name is how teammates address each other in `SendMessage` and how you address them in shutdown. Append the phase to disambiguate.

### Step 3 — Wait for notifications

The harness delivers teammate messages and idle notifications automatically as they arrive. You do NOT poll, tail logs, or check files to see progress. The workflow is:

1. Send your dispatches → end your turn
2. Wait for a real message (summary, peer DM, or completion result)
3. React appropriately (continue pipeline, send a redirect, dispatch a fix loop, etc.)

## Idle handling (critical)

**Idle ≠ done.** After every tool-use turn, a teammate automatically goes idle and sends an idle notification. This is NOT a signal that they are finished — it's just the system saying "I've handed the turn back, waiting for input."

You will get **many** idle notifications. Do not react to them individually. Rules:

- **Don't comment on idle.** The team protocol doc is explicit: "Don't comment on their idleness until it actually impacts your work."
- **Don't send reassurances** like "still waiting, no action" after every ping — those turns waste tokens.
- **React only to:**
  1. A real summary message (teammate explicitly reporting completion/progress)
  2. A peer DM addressed to you
  3. A `teammate_terminated` system message (confirms shutdown)
  4. The situation genuinely blocking your work (all teammates idle for ≥ 2 full minutes with no progress on the task you're blocked on)

## SendMessage patterns

### Mid-flight redirect (scope correction)

If you realize an agent is doing the wrong work (e.g., `shared-dev` creating design system files), send a redirect immediately. The agent will pick it up on its next tool round.

```
SendMessage({
    to: "shared-dev-code",
    summary: "Stop UI work — scope correction",
    message: "SCOPE CORRECTION — STOP all work on the design system immediately.\n\nThe design system (core/designsystem/) is presentation-dev's territory, not yours. Revert any files you touched under core/designsystem/ via `git checkout -- <file>`.\n\nYour real scope is: <what they should actually do>. See scope-boundaries.md in the kmp-feature-pipeline skill."
})
```

The agent receives the message on its next tool round and adjusts. If the agent is already idle, the message wakes it up.

### Peer notification (propagating a change)

If you need to tell one teammate about something another teammate did (e.g., "android-dev landed `OnboardingIllustrations.kt`, use it"), send directly to the relevant agent:

```
SendMessage({
    to: "presentation-dev-code",
    summary: "Use android-dev's illustration composables",
    message: "android-dev landed `OnboardingIllustrations.kt` in commonMain with three composables: `OnboardingFilesIllustration()`, `OnboardingCloudIllustration()`, `OnboardingLockIllustration()`. Use these in OnboardingScreen.kt instead of the placeholder boxes."
})
```

### Graceful shutdown

When a phase is complete and teammates have no more work, shut them down with a structured `shutdown_request` message:

```
SendMessage({
    to: "shared-dev-code",
    message: {
        type: "shutdown_request",
        reason: "Phase N complete. Thanks for the work — next phase is <X>."
    }
})
```

The teammate acknowledges with `shutdown_approved`, then the system emits a `teammate_terminated` notification. This is the clean lifecycle.

**Don't rely on timeouts or silent cleanup** — always send a `shutdown_request` when you're done with a team. This frees resources and makes the pipeline transitions observable.

## Team naming convention

Suggested format: `<unit>-<phase>-team`

Examples:
- `wave1-auth-code-team` — Phase 3 of Wave 1 auth
- `wave1-auth-tests-team` — Phase 5 of Wave 1 auth
- `wave1-auth-review-team` — Phase 6 of Wave 1 auth
- `login-screen-code-team` — Phase 3 of a "login screen" unit of work
- `offline-cache-tests-team` — Phase 5 of an "offline cache" feature

Different phases of the same unit of work get different teams. You do not re-use a team across phases — shut down the CODE team before creating the TEST team.

## What NOT to do

| Don't | Why |
|---|---|
| Spawn Phase 3 with just `Agent` tool calls, no `TeamCreate` | Agents become isolated siblings. Collisions on shared files. |
| Re-use a team name across phases | Previous phase's task list pollutes the new phase. Shut down + create a new team for each phase. |
| Name two agents the same (`shared-dev` + `shared-dev`) | `SendMessage({to: "shared-dev"})` becomes ambiguous. Use `shared-dev-code`, `shared-dev-tests`, etc. |
| Forget to shut down a team before moving on | Orphan teammates consume resources and send idle pings forever. |
| Send plain-text shutdown messages | Use the structured `{type: "shutdown_request", reason: "..."}` form — the protocol expects it and returns a proper `shutdown_approved`. |
| Poll `git status` or `ls` to check agent progress | Wasted turns. Trust the harness notifications. |
| React to every idle notification with a reassurance reply | Wasted turns. Silent waiting is fine. |

## The wave1-auth incident (case study)

**What happened (session 2026-04-10):** Phase 3 of the Wave 1 auth pixel-perfect pass was dispatched with 4 `Agent` tool calls in one message — but **no `TeamCreate` first**. Agents were siblings, not teammates.

**Consequences:**
1. `shared-dev` (mis-scoped to UI work — separate mistake) started writing `FoldioColors.kt` with the auth color tokens.
2. `presentation-dev` simultaneously started writing `FoldioColors.kt` with the same tokens, having no visibility into `shared-dev`'s writes.
3. When I sent `SendMessage` redirects to correct `shared-dev`'s scope, the agents still couldn't see each other — they had to discover the collision by reading files from disk.
4. `shared-dev` had to manually revert the DS files it created, but `bash rm` was blocked so it left stray files behind.
5. Two full agent turns were wasted on collision resolution that a proper team would have prevented.

**What should have happened:**
1. `TeamCreate({team_name: "wave1-auth-code-team", ...})` as the first tool call.
2. All 4 `Agent` calls in the same message, each with `team_name: "wave1-auth-code-team"`.
3. Scope correction redirect (`shared-dev` handing the design system to `presentation-dev`) would have been visible to the whole team via peer DM + shared task list.
4. Zero file collisions.

**Lesson encoded in this skill:** `TeamCreate` is Step 0 of Phase 3 / 5 / 6. No exceptions. The `SKILL.md` Hard Rules section lists this first.
