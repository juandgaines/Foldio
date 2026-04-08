---
name: kmp-feature-module
description: Scaffold a feature module with domain, data, presentation, and database layers. Use when creating a new feature, adding a module, or setting up Clean Architecture in Android or KMP projects.
---

# KMP Feature Module Scaffolding

This skill covers both **multi-module** (production KMP projects) and **single-module** (simpler or starter projects) approaches for building features with Clean Architecture. Multi-module splits each layer into its own Gradle module for strict isolation, while single-module keeps everything in one module organized by packages. Both follow the same domain/data/presentation/database layering.

## Quick Start

| What you need | Where to look |
|---|---|
| Step-by-step checklists & database integration | [scaffolding-checklist.md](scaffolding-checklist.md) |
| Multi-module structure, build files & conventions | [examples/multi-module.md](examples/multi-module.md) |
| Single-module structure, build files & migration | [examples/single-module.md](examples/single-module.md) |

## Choosing Your Approach

**Use Multi-Module if:**
- Team of 3+ developers
- Feature complexity spans multiple files per layer
- Strict code boundaries needed
- Plan for eventual iOS/Desktop support
- Large codebase with many features

**Use Single-Module if:**
- Solo developer or small team (1-2 people)
- MVP or prototype phase
- All features are relatively simple
- Quick time-to-market priority
- Early-stage project exploring architecture

**Migration:** Single → Multi-Module is straightforward — move package folders into their own Gradle modules and update dependencies.

## Convention Plugins (Multi-Module Only)

For multi-module projects, each layer uses a convention plugin:

| Layer | Plugin ID | Provides |
|---|---|---|
| `<name>/domain/` | `com.plcoding.convention.kmp.library` | Pure KMP, Kotlin Serialization, no Compose |
| `<name>/data/` | `com.plcoding.convention.kmp.library` | Pure KMP, Ktor, Kotlin Serialization, DataStore, no Compose |
| `<name>/presentation/` | `com.plcoding.convention.cmp.feature` | Compose Multiplatform, Koin, Navigation, Lifecycle + auto-adds core:presentation, core:designsystem |
| `<name>/database/` | `com.plcoding.convention.room` + `com.plcoding.convention.kmp.library` | Room, KSP, pure KMP, no Compose |

For more details on convention plugins, see the **CLAUDE.md** in your project root.

## Key Concept: Shared Database

**Important:** The database is **ONE shared application database**, not per-feature.

- All Room entities from all features live in a single `AppDatabase` class
- Each feature contributes its own entities and DAOs
- The database module registers all DAOs in the DI container for injection
- Features query the database through their repository/service interfaces

```
AppDatabase
  ├── ChatEntity, ChatMessageEntity      (chat feature)
  ├── UserEntity, UserProfileEntity      (user feature)
  └── NotificationEntity                 (notifications feature)
```

## Related Skills & Cross-References

- **Error handling & Result types** → See `kmp-error-handling` skill
- **API service implementations** → See `kmp-api-service` skill
- **Screen MVVM pattern** → See `kmp-screen` skill (Action, Event, State, ViewModel)
- **Navigation wiring** → See `kmp-navigation` skill (routes, NavGraphBuilder)
- **Koin DI setup** → See `kmp-di-module` skill (Koin configuration, module organization)
- **Room database setup** → See `kmp-room-database` skill (entities, DAOs, migrations)
- **Platform-specific code (expect/actual)** → See `kmp-platform-specific` skill
