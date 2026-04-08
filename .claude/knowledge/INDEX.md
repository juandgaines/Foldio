# Knowledge Database

Central index for project decisions, session history, and spec deviations. Load specific files based on what you need — do not load everything.

## How to Use

- **Starting a session:** Read this INDEX.md to understand recent context
- **Making a decision:** Create an ADR in `decisions/` using the template below
- **Ending a session:** User will ask to summarize — create a session log in `sessions/`
- **Deviating from spec:** Create a deviation record in `deviations/`

## Architecture Decision Records (ADRs)

Numbered records of significant technical decisions. Read when you need to understand WHY something was built a certain way.

| # | Decision | Status | Spec Alignment |
|---|---|---|---|
| [001](decisions/001-skill-architecture.md) | Skill files use routing-table pattern with lazy-loaded supporting files | Accepted | N/A (tooling) |
| [002](decisions/002-design-system-generic.md) | Design system uses role-based generic names, not app-specific prefixes | Accepted | N/A (tooling) |
| [003](decisions/003-upload-sse-integration.md) | Upload progress reported via SSE from server, not just local tracking | Accepted | 003, 006 |

## Spec Deviations

When implementation differs from spec, track it here. Read when implementing a feature to check for known deviations.

| # | Spec | Deviation | Reason |
|---|---|---|---|
| (none yet) | | | |

## Session Log

Chronological record of work sessions. Read the most recent 1-2 sessions for continuity.

| Date | Session | Key Outcomes |
|---|---|---|
| [2026-04-07/08](sessions/2026-04-07.md) | Skills optimization + CLAUDE.md creation | Restructured 6 skills (60% context reduction), added metadata to all 18, genericized design system, articulated upload-SSE flow, created CLAUDE.md |

---

## Templates

### ADR Template (decisions/NNN-short-name.md)
```
# ADR-NNN: Title

**Date:** YYYY-MM-DD
**Status:** Proposed | Accepted | Superseded by ADR-XXX
**Specs:** List of spec numbers this relates to (e.g., 003, 006, 014)

## Context
What prompted this decision? What problem are we solving?

## Decision
What did we decide and why?

## Alternatives Considered
What else was on the table? Why was it rejected?

## Consequences
What changes as a result? What trade-offs are we accepting?
```

### Session Log Template (sessions/YYYY-MM-DD.md)
```
# Session: YYYY-MM-DD

## Goals
What the user wanted to accomplish.

## Decisions Made
- ADR references or inline decisions with reasoning

## Work Completed
- Bullet list of concrete changes

## Spec Impact
- Any spec alignment notes or deviations introduced

## Open Items
- What's left for next session
```

### Deviation Template (deviations/NNN-short-name.md)
```
# DEV-NNN: Title

**Date:** YYYY-MM-DD
**Spec:** NNN-spec-name (section reference)
**Severity:** Minor | Moderate | Major

## Spec Says
Quote or summarize what the spec requires.

## Implementation Does
What we actually built and how it differs.

## Reason
Why we deviated — technical constraint, scope decision, or intentional improvement.

## Resolution Plan
Will this be reconciled later, or is the deviation permanent?
```
