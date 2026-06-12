---
name: kmp-architecture
description: Clean Architecture rules, layer constraints, dependency direction, core module boundaries, naming conventions, and key patterns (MVVM, Result, Koin, Ktor, Room). Use when implementing features, reviewing code for architecture compliance, or understanding what belongs in which layer.
---

# KMP Architecture Rules

Defines the architectural constraints for this Kotlin Multiplatform project. Every feature follows Clean Architecture with strict layer separation and unidirectional dependencies.

## Quick Start

| Task | File |
|---|---|
| Understand layer rules and what goes where | `examples/layer-rules.md` |
| Check naming conventions for files and packages | `examples/naming-conventions.md` |
| Understand core module responsibilities | `examples/core-modules.md` |

## Architecture Overview

```
feature/<name>/
  domain/       # Interfaces, models, use cases (no platform deps)
  data/         # Ktor services, DTOs, mappers, Room DAOs
  presentation/ # Compose screens, ViewModels, State/Action/Event
  database/     # Room entities, DAOs (shared AppDatabase)
```

## Code style — comments

Comment the **why** (intent, invariant, gotcha, issue/ADR ref), not the what. Default to **1–2 lines**; if a comment is longer than the code it explains, cut it. KDoc = one-line summary + only non-obvious params. No line-by-line narration or multi-paragraph essays. Link issues/ADRs by number, don't transcribe them. (Constitution §I.)

## Dependency Direction

Dependencies flow **inward only** — outer layers depend on inner layers, never the reverse.

```
┌──────────────────────────────────────┐
│         Presentation                 │  Depends on: domain, core:presentation,
│  Screens, ViewModels, Navigation     │              core:designsystem
├──────────────────────────────────────┤
│         Data                         │  Depends on: domain, core:domain,
│  Ktor services, DTOs, Mappers        │              core:data, core:database
├──────────────────────────────────────┤
│         Database                     │  Depends on: domain, core:domain,
│  Room entities, DAOs                 │              core:database
├──────────────────────────────────────┤
│         Domain                       │  Depends on: core:domain ONLY
│  Interfaces, Models, Use Cases       │  NO platform deps, NO framework deps
└──────────────────────────────────────┘
```

**Hard rules:**
- Domain NEVER depends on data, presentation, or database
- Presentation NEVER depends on data directly — only through domain interfaces
- Data implements domain interfaces, presentation consumes them via DI
- Database layer contributes entities to the shared `AppDatabase`

## Key Patterns

| Pattern | Implementation | Details in skill |
|---|---|---|
| **MVVM** | `ViewModel` + `StateFlow<State>` + sealed `Action` + sealed `Event` | `kmp-screen` |
| **Custom Result** | `Result<D, E>` sealed interface (NOT `kotlin.Result`) | `kmp-error-handling` |
| **DI** | Koin — constructor injection, `singleOf(::Impl) bind Interface::class` | `kmp-di-module` |
| **HTTP** | Ktor with `safeCall` / `platformSafeCall` (expect/actual) | `kmp-api-service` |
| **Database** | Room — single shared `AppDatabase`, multi-feature entities | `kmp-room-database` |
| **Navigation** | Jetbrains Compose Navigation with `@Serializable` typed routes | `kmp-navigation` |
| **Text input** | `TextFieldState` (modern Compose pattern, not value/onValueChange) | `kmp-design-system` |
| **Events** | `Channel<Event>` + `receiveAsFlow()` + `ObserveAsEvents` | `kmp-observe-events` |
| **Dispatchers** | `DispatcherProvider` interface — never hardcode `Dispatchers.IO` | `kmp-dispatcher-provider` |
| **Platform code** | `expect`/`actual` declarations organized by source set | `kmp-platform-specific` |

## Layer Boundary Violations (Anti-Patterns)

- Importing Ktor, Room, or Android/iOS APIs in domain
- ViewModel calling Ktor directly instead of a domain service interface
- DTOs leaking into presentation — always map to domain models first
- Entities leaking into domain — always map to domain models
- Hardcoding `Dispatchers.IO` instead of injecting `DispatcherProvider`
- Using `kotlin.Result` instead of the custom `Result<D, E>`
- Using `collectAsState` instead of `collectAsStateWithLifecycle`

## Related Skills

- **kmp-feature-module** — Scaffolding a new feature (step-by-step checklist, build files)
- **kmp-screen** — Creating the 5-file MVVM screen structure
- **kmp-api-service** — Building Ktor service implementations
- **kmp-error-handling** — Result type definitions and error handling patterns
- **kmp-di-module** — Koin module organization and registration
- **kmp-room-database** — Room database setup, entities, DAOs, migrations
