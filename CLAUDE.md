# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Foldio is a Kotlin Multiplatform (KMP) file management app targeting Android and iOS with shared Compose Multiplatform UI. Users upload, organize, preview, and sync files across devices with offline access, versioning, and conflict resolution.

## Build Commands

```bash
# Android
./gradlew :composeApp:assembleDebug          # Build shared library
./gradlew :androidApp:installDebug           # Install on connected device/emulator
./gradlew :androidApp:assembleRelease        # Release build

# Tests
./gradlew :composeApp:allTests               # Run all tests (common + platform)
./gradlew :composeApp:testDebugUnitTest      # Android unit tests only

# Checks
./gradlew :composeApp:lint                   # Lint check
./gradlew build                              # Full project build

# iOS
# Open iosApp/iosApp.xcodeproj in Xcode, then build/run
```

**After implementing a feature:** Always run `./gradlew :composeApp:assembleDebug` to verify compilation. If tests exist for the feature, run them before considering the task complete.

## Module Structure

```
Foldio/
  composeApp/          # Shared KMP library (commonMain, androidMain, iosMain)
  androidApp/          # Android entry point (MainActivity, depends on :composeApp)
  iosApp/              # iOS entry point (Xcode project, imports ComposeApp framework)
```

- **commonMain** — All shared business logic, domain models, data layer, and Compose UI
- **androidMain** — Android-specific `actual` implementations (WorkManager, Keystore, etc.)
- **iosMain** — iOS-specific `actual` implementations (BGTaskScheduler, Keychain, etc.)
- **jvmCommonMain** — Shared JVM code for Android + Desktop (if added)

## Key Configuration

| Setting | Value |
|---|---|
| Kotlin | 2.3.20 |
| Compose Multiplatform | 1.10.3 |
| Android compileSdk / targetSdk | 36 |
| Android minSdk | 29 |
| Application ID | `com.plcoding.foldio` |
| Gradle | 9.4.1 (configuration cache + build cache enabled) |

## Architecture

The project follows **Clean Architecture** with feature modules organized by layer:

```
feature/<name>/
  domain/       # Interfaces, models, use cases (no platform deps)
  data/         # Ktor services, DTOs, mappers, Room DAOs
  presentation/ # Compose screens, ViewModels, State/Action/Event
  database/     # Room entities, DAOs (shared AppDatabase)
```

Core modules provide shared infrastructure:
- `core/domain` — Result type, DataError, DispatcherProvider interface
- `core/data` — Networking (Ktor HttpClient, safeCall, platformSafeCall), SessionStorage
- `core/presentation` — UiText, shared Compose utilities
- `core/designsystem` — Reusable UI components, Material3 theme
- `core/database` — Shared Room AppDatabase, migrations
- `core/test` — TestDispatcherProvider, test utilities

### Patterns

- **MVVM** with `ViewModel` + `StateFlow<State>` + sealed `Action` + sealed `Event`
- **Custom `Result<D, E>`** sealed interface (NOT `kotlin.Result`) with `.onSuccess()` / `.onFailure()`
- **Koin** for dependency injection (constructor injection, `singleOf(::Impl) bind Interface::class`)
- **Ktor** for HTTP with platform-specific error handling via `expect`/`actual` `platformSafeCall`
- **Room** for local database (single shared AppDatabase, multi-feature entities)
- **Jetbrains Compose Navigation** with `@Serializable` typed routes
- **TextFieldState** for text input (modern Compose pattern, not value/onValueChange)

## Spec Documents — Requirements & Acceptance Criteria

Load the relevant spec document based on the feature being implemented:

| Feature | Spec File | Priority |
|---|---|---|
| Authentication & Sessions | `docs/spec-sections/001-auth-sessions-spec.md` | Critical |
| File & Folder Management | `docs/spec-sections/002-file-folder-management-spec.md` | Critical |
| Upload & Download | `docs/spec-sections/003-upload-download-spec.md` | Critical |
| File Preview | `docs/spec-sections/004-file-preview-spec.md` | Medium |
| File Versioning | `docs/spec-sections/005-file-versioning-spec.md` | Important |
| Multi-Device Sync (SSE) | `docs/spec-sections/006-multi-device-sync-spec.md` | Critical |
| Conflict Resolution (OCC) | `docs/spec-sections/007-conflict-resolution-spec.md` | Critical |
| Offline Access | `docs/spec-sections/008-offline-access-spec.md` | Important |
| Storage Management | `docs/spec-sections/009-storage-management-spec.md` | Medium |
| Camera Access | `docs/spec-sections/010-camera-access-spec.md` | Medium |
| User Settings | `docs/spec-sections/011-user-settings-spec.md` | Medium |
| Device Compatibility | `docs/spec-sections/012-device-compatibility-spec.md` | Important |
| Performance | `docs/spec-sections/013-performance-spec.md` | Important |
| Reliability | `docs/spec-sections/014-reliability-spec.md` | Critical |
| Security | `docs/spec-sections/015-security-spec.md` | Critical |
| Data Durability | `docs/spec-sections/016-data-durability-spec.md` | Critical |

**When implementing a feature:** Read the relevant spec document first to understand the acceptance criteria. Cross-reference related specs (e.g., uploads touch reliability, security, and storage specs).

## Backend API — Endpoint Reference

API docs live in `docs/backend-api/`. When implementing an API service, read the index for the endpoint table, then load the relevant section:

| Section | File | Endpoints |
|---|---|---|
| Overview (base URL, auth, errors, pagination) | `docs/backend-api/00-overview.md` | — |
| Authentication | `docs/backend-api/01-authentication.md` | 6 |
| Account | `docs/backend-api/02-account.md` | 2 |
| Items (Files & Folders) | `docs/backend-api/03-items.md` | 12 |
| File Upload Flow | `docs/backend-api/04-upload-flow.md` | 5 |
| SSE Events | `docs/backend-api/05-sse-events.md` | 2 |
| Version Management | `docs/backend-api/06-versions.md` | 7 |
| Search | `docs/backend-api/07-search.md` | 1 |
| Storage | `docs/backend-api/08-storage.md` | 1 |
| Error Reference | `docs/backend-api/09-errors.md` | — |

**When implementing an endpoint:** Read `docs/backend-api/index.md` for the full endpoint table, then load the specific section file for request/response details.

## Skills — Implementation Patterns

Local skills in `.claude/skills/` provide code patterns for specific tasks. Each skill has a lean SKILL.md with a routing table pointing to detailed examples. Load only what's relevant:

| Task | Skill |
|---|---|
| Create API service (Ktor, DTOs, mappers) | `kmp-api-service` |
| Schedule background work (WorkManager/BGTask) | `kmp-background-task` |
| Upload files in chunks with resume | `kmp-chunked-upload` |
| Encrypt data at rest (Room, SQLCipher) | `kmp-data-encryption` |
| Build UI components (buttons, fields, dialogs) | `kmp-design-system` |
| Set up Koin DI modules | `kmp-di-module` |
| Inject coroutine dispatchers for testing | `kmp-dispatcher-provider` |
| Coroutine patterns (cancellation, main-safety, scopes, async) | `kmp-coroutines` |
| Platform secure storage (Keystore/Keychain) | `kmp-encryption` |
| Error handling with Result types | `kmp-error-handling` |
| Scaffold a new feature module | `kmp-feature-module` |
| Offline-first sync with OCC | `kmp-file-sync` |
| Compose Navigation with typed routes | `kmp-navigation` |
| One-time UI events (ObserveAsEvents pattern) | `kmp-observe-events` |
| Paging 3 pagination | `kmp-pagination` |
| expect/actual platform code | `kmp-platform-specific` |
| Room database setup | `kmp-room-database` |
| Create MVVM screens (5 files) | `kmp-screen` |
| SSE real-time streaming | `kmp-sse-client` |
| JWT token management & refresh | `kmp-token-management` |

### Skill Combinations for Common Features

- **Upload flow:** `kmp-chunked-upload` + `kmp-background-task` + `kmp-sse-client` (see `kmp-background-task/examples/sse-progress-observation.md` for integration)
- **New feature from scratch:** `kmp-feature-module` → `kmp-screen` → `kmp-navigation` → `kmp-di-module` → `kmp-api-service`
- **Secure local storage:** `kmp-room-database` + `kmp-data-encryption` + `kmp-encryption`
- **Offline-first data:** `kmp-api-service` + `kmp-room-database` + `kmp-file-sync`

## Agent Team — Parallel Development Pipeline

8 agents in `.claude/agents/` form a 5-phase pipeline. Enable `CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS=1` for full coordination. See ADR-002 for full rationale.

| Agent | Model | Phase | Role |
|---|---|---|---|
| spec-analyzer | sonnet | 1-PLAN | Parse specs into testable acceptance checklists |
| designer | opus | 2-DESIGN / 4-AUDIT | Create/update Figma screens from base file, write design cache, audit implementation |
| shared-dev | opus | 3-CODE | Domain, data, DI, Room in commonMain; writes expect declarations |
| android-dev | opus | 3-CODE | actual implementations in androidMain (WorkManager, Keystore) |
| ios-dev | opus | 3-CODE | actual implementations in iosMain (BGTaskScheduler, Keychain) |
| presentation-dev | opus | 3-CODE | Screens, ViewModels, navigation (reads design cache) |
| code-reviewer | sonnet | 4-REVIEW | Architecture + pattern compliance |
| acceptance-verifier | sonnet | 4-REVIEW | Spec criteria vs implementation mapping |

**Pipeline:** PLAN → DESIGN → CODE (parallel) → REVIEW + AUDIT (parallel) → FIX (targeted loop)

**Design cache:** Designer writes `docs/design-cache/<feature>.md` so devs read design specs locally (zero Figma MCP calls). Figma MCP configured in `.mcp.json`.

## Cross-Cutting Requirements

These apply to every feature — do not read separate specs for these, just follow them:

- **Reliability:** Uploads survive app kill and device restart. Never show blank screen for previously loaded data. Surface failures with actionable recovery.
- **Security:** All locally cached files encrypted at rest. Session tokens: short-lived in memory, long-lived encrypted on disk. No credentials in client code.
- **Offline:** Previously downloaded files remain accessible. Folder structure visible offline. All writes blocked when offline (no offline write queue in v1).
- **Data Durability:** Version history never auto-deleted from server. Local eviction removes cached bytes only (records retained). User-initiated deletion is the only permanent removal.
- **Performance:** Jank-free scrolling on 100+ items. Thumbnails load with placeholders (no layout shift). UI never blocks during heavy operations.

## Knowledge Tracking

Three systems work together — use the right one for each type of information:

| System | What | Auto-loads? | Docs |
|---|---|---|---|
| **CLAUDE.md** (this file) | Permanent project rules, architecture, build commands | Yes, every session | [docs](https://docs.anthropic.com/en/docs/claude-code/settings#claude-md) |
| **Auto Memory** (`/memory`) | Project status, session history, decision context | Yes, first 200 lines | [docs](https://docs.anthropic.com/en/docs/claude-code/settings#memory) |
| **`docs/decisions/`** | Architecture Decision Records (ADRs) with full reasoning | No, load on demand | [ADR standard](https://adr.github.io/) |

### Architecture Decisions

Documented in `docs/decisions/` as numbered ADRs. Read when you need to understand WHY something was built a certain way. Create a new ADR when making significant architectural choices that affect multiple features or establish patterns.

### Spec Deviations

Tracked in `docs/deviations/` when implementation intentionally differs from spec documents in `docs/spec-sections/`.

### Session Continuity

Claude's auto-memory tracks project status and session history. At session end, when asked to summarize:

1. Update the `project_status.md` memory with current state and next priorities
2. Create a session memory file with decisions made and work completed
3. Create ADRs in `docs/decisions/` for significant architectural decisions
4. Create deviation records in `docs/deviations/` if implementation differs from spec
