# ADR-001: Knowledge Tracking Uses Claude Code's Official Patterns

**Date:** 2026-04-08
**Status:** Accepted
**Specs:** N/A (developer workflow)

## Context

The project needed a system to track architectural decisions, session history, and spec deviations across Claude Code sessions. An initial custom system (`.claude/knowledge/`) was built but investigation revealed it fights the framework — Claude Code has three official persistence mechanisms designed for this purpose.

## Decision

Use Claude Code's official three-layer system instead of custom directories:

1. **CLAUDE.md** (auto-loaded every session) — Permanent project rules, architecture, build commands, spec routing table, skill reference
2. **Auto Memory** (`/memory`, auto-loaded first 200 lines) — Project status, session summaries, decision context. Machine-local, managed by Claude.
3. **`docs/decisions/`** (version-controlled, loaded on demand) — Architecture Decision Records (ADRs) with full reasoning, spec coverage map, templates

Spec deviations tracked in `docs/deviations/` alongside specs.

## Alternatives Considered

- **Custom `.claude/knowledge/` directory:** Worked but doesn't auto-load, sits in `.claude/` which is reserved for Claude Code config, not discoverable by the framework
- **Everything in CLAUDE.md:** Would bloat the file beyond 200 lines, mixing permanent rules with ephemeral session state
- **Everything in auto-memory:** ADRs need to be version-controlled and shared across machines — auto-memory is machine-local only

## Consequences

- New sessions auto-load project status and recent context without manual file reads
- ADRs are version-controlled in git (reviewable in PRs, shared across team)
- Session summaries persist across Claude Code sessions via auto-memory
- At session end, user asks to summarize → Claude updates memory + creates ADRs as needed
- References: [Claude Code Memory docs](https://docs.anthropic.com/en/docs/claude-code/settings#memory), [CLAUDE.md docs](https://docs.anthropic.com/en/docs/claude-code/settings#claude-md), [ADR standard](https://adr.github.io/)
