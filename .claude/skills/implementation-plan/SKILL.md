---
name: implementation-plan
description: Generate a master implementation plan from specs and API docs using parallel agent analysis. Produces dependency graphs, wave ordering, step-level PRs, agent assignments, and risk registers. Use when starting a new project or major feature set that needs structured planning.
---

# Implementation Planning Process

A repeatable process for turning spec documents + API docs into a structured, dependency-ordered implementation plan with parallel agent execution.

## Quick Start

| Phase | File |
|---|---|
| Full planning process (step-by-step) | `examples/planning-process.md` |

## When to Use

- Starting a new project with multiple features and specs
- Adding a major feature set that spans multiple modules
- Re-planning after significant scope changes
- Onboarding a new team that needs to understand execution order

## Process Overview

```
Phase 1: GATHER    -> Deploy 3 parallel agents to analyze inputs
Phase 2: SYNTHESIZE -> Combine findings into dependency graph + waves
Phase 3: SEGMENT   -> Break waves into reviewable steps (~400-600 lines each)
Phase 4: ASSIGN    -> Map agents to steps based on source set ownership
Phase 5: VALIDATE  -> Cross-reference plan against inputs for consistency
```

## Key Principles

- **Every step = one reviewable PR.** No step generates more than ~400-600 lines.
- **Dependencies are explicit.** Each step lists what it depends on and what it's parallel with.
- **Agents own source sets, not features.** shared-dev owns commonMain, android-dev owns androidMain, etc.
- **Infrastructure before features.** Error types, encryption, DI, and design system must exist before any feature code.
- **Critical path drives ordering.** Identify the longest sequential chain; everything else can absorb delays.
