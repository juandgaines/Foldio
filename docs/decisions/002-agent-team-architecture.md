# ADR-002: Agent Team Architecture for Parallel KMP Development

**Date:** 2026-04-08
**Status:** Accepted
**Specs:** All (cross-cutting workflow)

## Context

Foldio is a KMP/CMP project with Clean Architecture targeting Android and iOS. Feature implementation touches multiple layers (domain, data, presentation) and multiple source sets (commonMain, androidMain, iosMain). Sequential implementation creates bottlenecks — platform devs wait on shared code, reviewers wait on all devs, and spec verification happens too late to catch gaps efficiently.

The project has 16 spec documents with acceptance criteria, 18 implementation skills, and cross-cutting requirements (reliability, security, offline, performance, data durability) that apply to every feature. Manual coordination of these concerns is error-prone.

## Decision

Define 8 custom subagents in `.claude/agents/` organized into a 5-phase pipeline:

### Phase 1: PLAN (Sequential)
- **`spec-analyzer`** (sonnet, read-only) — Parses spec documents from `docs/spec-sections/`, extracts testable acceptance criteria, cross-references cross-cutting requirements, produces structured checklist consumed by all downstream agents.

### Phase 2: DESIGN (Sequential, after PLAN)
- **`designer`** (opus, Figma MCP read+write) — Reads spec checklist + existing base Figma file, creates/updates screens and components in Figma, writes design cache to `docs/design-cache/<feature>.md` for dev agents to consume without calling Figma MCP. Uses `kmp-design-system` skill for Compose alignment.

### Phase 3: CODE (Parallel via worktree isolation)
- **`shared-dev`** (opus, worktree) — Owns `commonMain` domain interfaces, data layer, DI modules, Room entities. Writes `expect` declarations as contracts for platform devs.
- **`android-dev`** (opus, worktree) — Owns `androidMain` actual implementations (WorkManager, Keystore, OkHttp engine). Implements `actual` from shared-dev's `expect`.
- **`ios-dev`** (opus, worktree) — Owns `iosMain` actual implementations (BGTaskScheduler, Keychain, Darwin engine). Implements `actual` from shared-dev's `expect`.
- **`presentation-dev`** (opus, worktree) — Owns screens, ViewModels, navigation in `commonMain` presentation layer. Reads design cache for UI specs. Depends on domain interfaces + design cache.

### Phase 4: REVIEW + AUDIT (Parallel, read-only)
- **`code-reviewer`** (sonnet, read-only) — Validates Clean Architecture boundaries, MVVM pattern compliance, error handling patterns, security checks, concurrency rules.
- **`acceptance-verifier`** (sonnet, read-only) — Maps implementation back to spec acceptance criteria, produces pass/fail report with file:line evidence.
- **`designer`** (audit mode) — Lightweight comparison of implementation against Figma designs. Invokes spec-analyzer as subagent to filter findings. Annotates Figma with implementation status.

### Phase 5: FIX (Loop back to Phase 3 if gaps found)

### Design Cache Strategy

**Figma base file:** `https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=9-353`

The designer writes `docs/design-cache/<feature>.md` after creating Figma designs. Dev agents read this cache instead of calling Figma MCP, avoiding redundant API calls and token consumption. Cache includes: design tokens, screen specs, component specs, interaction flows, and **Figma screenshots** (`docs/design-cache/screenshots/<feature>/`) captured via `get_screenshot` as proof that designs are human-authored in Figma, not auto-generated. Each screen section includes the screenshot reference and a deep link to its Figma frame. Invalidated when designer modifies Figma during audit (screenshots are recaptured).

### Parallelism Strategy

Source set isolation enables zero-conflict parallel work:
- shared-dev writes `commonMain` domain/data
- android-dev writes `androidMain` exclusively
- ios-dev writes `iosMain` exclusively
- presentation-dev writes `commonMain/presentation` (no overlap with shared-dev's domain/data)
- designer writes to Figma + `docs/design-cache/` only (no source code edits)

Each dev agent uses `isolation: worktree` for separate git branches. Review agents are read-only (tools restricted to Read, Grep, Glob). Designer reads code but only writes to Figma and cache files.

### Communication Protocol

- Designer works upstream — creates Figma designs before devs code
- Dev agents read `docs/design-cache/<feature>.md` (zero Figma MCP calls, token-efficient)
- Designer audits downstream — lightweight comparison after devs finish
- Designer invokes spec-analyzer as subagent to filter audit findings (only spec violations, no cosmetic noise)
- Lead orchestrator does not relay messages — agents use shared task list with `blockedBy` dependencies

### Skill Loading Per Agent

Each agent loads only relevant skills to keep context focused:
- shared-dev: feature-module, api-service, error-handling, di-module, room-database, dispatcher-provider, coroutines, file-sync, token-management, pagination
- android-dev / ios-dev: platform-specific, background-task, encryption, chunked-upload, sse-client, dispatcher-provider, coroutines
- presentation-dev: screen, navigation, design-system, pagination, di-module, dispatcher-provider, coroutines, error-handling, observe-events
- designer: design-system

### Model Selection

- Dev agents use opus for complex code generation
- Designer uses opus for creative design work and reasoning
- Review/analysis agents use sonnet for cost efficiency (they read, not write)

### Agent Teams (Experimental)

For full inter-agent coordination (shared task lists, direct messaging between agents), enable `CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS=1`. Without this flag, agents still work as subagents reporting back to the main session.

## Alternatives Considered

- **Single agent doing everything:** No parallelism, long feedback loops, context window fills quickly on multi-layer features
- **Only 3 agents (dev/review/test):** Misses the KMP-specific parallelism opportunity — platform devs CAN work simultaneously because source sets don't overlap
- **All agents on opus:** Unnecessary cost for read-only review agents that don't generate code
- **No worktree isolation:** File conflicts between parallel dev agents editing the same checkout

## Consequences

- Feature implementation can parallelize across 4 dev agents after spec analysis and design
- Design happens before code — devs implement from Figma designs, not guesswork
- Design cache (`docs/design-cache/`) avoids redundant Figma MCP calls across agents
- Review happens against structured acceptance criteria, not subjective judgment
- Designer audit filters through spec-analyzer — only spec violations, no cosmetic noise
- Platform-specific work (Android/iOS) never blocks on each other
- Presentation dev starts after both domain interfaces AND design cache are ready
- Review agents enforce project patterns consistently (no drift across features)
- Cost scales with agent count — each agent has its own context window
- Requires `CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS=1` for full team coordination
- Agent definitions are version-controlled in `.claude/agents/` and shared across team
- Figma MCP configured in `.mcp.json` at project root (OAuth auth)
