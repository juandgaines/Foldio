# ADR-001: Skill Files Use Routing-Table Pattern

**Date:** 2026-04-07
**Status:** Accepted
**Specs:** N/A (developer tooling)

## Context

The project has 18 Claude Code skills totaling ~17,300 lines. SKILL.md files contained full implementations inline (up to 394 lines), loaded into context every time a skill triggered — regardless of what the user actually needed. This wasted context window on irrelevant code.

## Decision

Restructure all SKILL.md files to follow a **routing-table pattern** (modeled after the kmp-design-system skill):
- SKILL.md is a lean router (60-100 lines max) with a Quick Start table pointing to supporting files
- Detailed code, examples, and templates live in separate files loaded on demand
- Monolithic example files split by use case (e.g., platform-specific, strategy-specific)

All 18 skills also received standardized YAML frontmatter with `name` and `description` fields using "Android or KMP" trigger wording.

## Alternatives Considered

- **Keep inline but trim:** Would still load unnecessary code every trigger
- **Single monolithic example per skill:** Loads everything even when user needs one section

## Consequences

- ~60% reduction in SKILL.md context load (1,312 → ~530 lines across 6 restructured skills)
- Claude reads only the supporting file relevant to the user's task
- Skills trigger for both Android and KMP prompts (broader trigger surface)
- New skills should follow this pattern from the start
