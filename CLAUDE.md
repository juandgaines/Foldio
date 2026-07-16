# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Foldio is a Kotlin Multiplatform (KMP) file management app targeting Android and iOS with shared Compose Multiplatform UI. Users upload, organize, preview, and sync files across devices with offline access, versioning, and conflict resolution.

## Build Commands

```bash
# Android
./gradlew :composeApp:compileDebugKotlinAndroid  # Compile-check the shared lib (androidMain)
./gradlew :androidApp:assembleDebug          # Build the installable app APK (device build)
./gradlew :androidApp:installDebug           # Build + install on connected device/emulator
./gradlew :androidApp:assembleRelease        # Release build
# NOTE: ':composeApp' is a KMP *library* module — it has NO assembleDebug/testDebugUnitTest
# task. The installable app is ':androidApp'. Use :composeApp:compile*/allTests for the lib.

# Tests
./gradlew :composeApp:allTests               # Run all tests (commonTest runs iOS-only — see below)
./gradlew :composeApp:iosSimulatorArm64Test  # commonTest actually executes here (no JVM host-test task)

# Checks
./gradlew :composeApp:lint                   # Lint check
./gradlew build                              # Full project build

# iOS
# Open iosApp/iosApp.xcodeproj in Xcode, then build/run
```

**After implementing a feature:** Always run `./gradlew :composeApp:compileAndroidMain :composeApp:compileTestKotlinIosSimulatorArm64` to verify compilation on both platforms (or `:androidApp:assembleDebug` for a full app build). If tests exist for the feature, run them before considering the task complete.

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

Clean Architecture with feature modules organized by layer (`domain/`, `data/`, `presentation/`, `database/`). Core modules (`core/domain`, `core/data`, `core/presentation`, `core/designsystem`, `core/database`, `core/test`) provide shared infrastructure.

**For full architecture rules, layer constraints, naming conventions, and patterns** → load the `kmp-architecture` skill.

**Project principles** (incl. concise-comment rule — document the *why* in 1–2 lines, no narration) live in `.specify/memory/constitution.md`.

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
| ~~Camera Access~~ (DISCARDED — out of product scope) | `docs/spec-sections/010-camera-access-spec.md` (tombstone) | — |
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
| Items (Files & Folders) | `docs/backend-api/03-items.md` | 15 |
| File Upload Flow | `docs/backend-api/04-upload-flow.md` | 5 |
| SSE Events | `docs/backend-api/05-sse-events.md` | 2 |
| Version Management | `docs/backend-api/06-versions.md` | 6 |
| Search | `docs/backend-api/07-search.md` | 1 |
| Storage | `docs/backend-api/08-storage.md` | 1 |
| Error Reference | `docs/backend-api/09-errors.md` | — |
| Conflict Resolution | `docs/backend-api/10-conflict-resolution.md` | 3 |
| Async Operations | `docs/backend-api/11-operations.md` | 1 |

**When implementing an endpoint:** Read `docs/backend-api/index.md` for the full endpoint table, then load the specific section file for request/response details.

## Skills — Implementation Patterns

Local skills in `.claude/skills/` provide code patterns for specific tasks. Each skill has a lean SKILL.md with a routing table pointing to detailed examples. Load only what's relevant:

| Task | Skill |
|---|---|
| Architecture rules, layer constraints, naming conventions | `kmp-architecture` |
| Create API service (Ktor, DTOs, mappers) | `kmp-api-service` |
| Schedule background work (WorkManager/BGTask) | `kmp-background-task` |
| Upload files in chunks with resume | `kmp-chunked-upload` |
| Encrypt data at rest (Room, SQLCipher) | `kmp-data-encryption` |
| Build UI components (buttons, fields, dialogs) | `kmp-design-system` |
| Set up Koin DI modules | `kmp-di-module` |
| Inject coroutine dispatchers for testing | `kmp-dispatcher-provider` |
| Coroutine patterns (cancellation, main-safety, scopes, async) | `kmp-coroutines` |
| Platform secure storage (Keystore/Keychain) | `kmp-encryption` |
| Biometric unlock + master-key wrap (vault + store + enrolment signal) | `kmp-biometric-unlock` |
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
| Generate implementation plans from specs (agent process) | `implementation-plan` |
| Cross-reference docs for inconsistencies | `cross-reference-audit` |
| Orchestrate the 8-agent team for a net-new feature / wave | `kmp-feature-pipeline` |
| Orchestrate the 8-agent team for bug fixes / DS migrations / feature upgrades | `kmp-improvement-pipeline` |
| Capture + verify Compose UI screenshots against golden references | `kmp-compose-screenshot` |
| Compare Figma designs vs android-cli layout JSON vs Compose golden PNGs (Phase 6 audit) | `kmp-visual-comparison` |

### Skill Combinations for Common Features

- **Upload flow:** `kmp-chunked-upload` + `kmp-background-task` + `kmp-sse-client` (see `kmp-background-task/examples/sse-progress-observation.md` for integration)
- **New feature from scratch:** `kmp-feature-module` → `kmp-screen` → `kmp-navigation` → `kmp-di-module` → `kmp-api-service`
- **Secure local storage:** `kmp-room-database` + `kmp-data-encryption` + `kmp-encryption`
- **Offline-first data:** `kmp-api-service` + `kmp-room-database` + `kmp-file-sync`

### Pipeline selection

Two sibling pipelines orchestrate the 8-agent team. Pick by what the work operates on:

- **Net-new feature / wave against a fresh spec** → `kmp-feature-pipeline`
- **Bug fix / design-system migration / feature upgrade on code that already ships** → `kmp-improvement-pipeline`

Both share `team-protocol.md`, `scope-boundaries.md`, and `git-flow.md` (which live in the feature pipeline; the improvement pipeline cross-references them). Do not run both pipelines on the same unit of work.

## Agent Team — Parallel Development Pipeline

8 agents in `.claude/agents/` form a 5-phase pipeline. Enable `CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS=1` for full coordination. See ADR-002 for full rationale.

| Agent | Model | Phase | Role |
|---|---|---|---|
| spec-analyzer | sonnet | 1-PLAN | Parse specs into testable acceptance checklists |
| designer | opus | 2-DESIGN / 6-AUDIT | Create/update Figma screens from base file, write design cache, audit implementation |
| shared-dev | opus | 3-CODE | Domain, data, DI, Room in commonMain; writes expect declarations |
| android-dev | opus | 3-CODE | actual implementations in androidMain (WorkManager, Keystore) |
| ios-dev | opus | 3-CODE | actual implementations in iosMain (BGTaskScheduler, Keychain) |
| presentation-dev | opus | 3-CODE | Screens, ViewModels, navigation (reads design cache) |
| code-reviewer | sonnet | 6-REVIEW + 6d-verify | Architecture + pattern compliance; verifies external-review fixes don't regress architecture |
| acceptance-verifier | sonnet | 7-ACCEPTANCE | Spec criteria vs implementation mapping |

**Pipeline:** PLAN → DESIGN → CODE (parallel) → REVIEW + AUDIT (parallel) → [push + PR] → EXTERNAL REVIEW (Phase 6c) → ACCEPTANCE → FIX loops as needed

**Figma base file:** `https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio`

**Figma section references** (source of truth — re-fetch via Figma MCP whenever you touch a section; the design has been revised, so prior design-cache entries may be stale):

| Section | Figma URL | Node ID |
|---|---|---|
| **DS components** (canonical components — buttons, fields, dialogs, etc.) | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=813-158 | `813:158` |
| Auth feature | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-705 | `1:705` |
| Home feature | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3 | `755:3` |
| Files browsing | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1595 | `1139:1595` |
| Search (derived from file browsing) | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1211-6744 | `1211:6744` |
| Recents | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1279-7381 | `1279:7381` |
| Sync section | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1444-8111 | `1444:8111` |
| Edge cases | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1578-8774 | `1578:8774` |
| Settings | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1597-9656 | `1597:9656` |
| Opening files | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2082-13333 | `2082:13333` |
| Quota recovery (upload) | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2652-14715 | `2652:14715` |
| Quota error snackbar | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2652-14768 | `2652:14768` |

**DS components is the source of truth** — when a screen-level mock and the DS component disagree, the DS node wins. Re-implement / update components against the DS section before re-doing feature screens.

**Design cache:** Designer writes `docs/design-cache/<feature>.md` with Figma screenshots as proof that designs are authored in Figma (not auto-generated). Devs read the cache + screenshots locally (zero Figma MCP calls). Figma MCP configured in `.mcp.json`. **Note (2026-05-07):** The Figma file has been revised across all sections above — existing design-cache entries should be treated as stale and re-generated by the designer agent before the next round of feature work.

### Pending Designer Tasks

| Task | File | Blocker |
|------|------|---------|
| Auth design follow-ups: password-change confirm screen (no Figma frame), deep-link host/path mismatch (#247), iOS AppIcon rebrand. (A–E Figma reconciliation batch shipped 2026-06-11.) | `docs/design-cache/auth-figma-pending-tasks.md` | Figma authoring / product approval (#247 is functional) |
| Provide light/dark variants for extended colors (success, warning, offline, `fileKind*`). (#307 landed light `surfaceElevated`/`outlineSubtle` so storage/breakdown cards are legible in light mode; the rest still need Figma light values.) | `docs/design-cache/extended-colors-pending-task.md` | Designer input needed |
| Add `snackbar / Kind=Progress` Figma variant (in-app upload progress); needed for R5.2b background uploads | `docs/design-cache/r5-2a-pending-tasks.md` | Figma edit access for `juandavidgaines@gmail.com` |
| Normalise `FoldioSnackbar` icon glyphs to match Figma (`check_circle`, `cancel`) — MINOR DS polish | `docs/design-cache/r5-2a-pending-tasks.md` | None — single-line code change |
| Home design follow-ups: error-banner X-glyph, offline-banner color, empty-state CTA + "Available offline" Figma frames; open decisions (empty-Home breakdown card, `extended.offline` #66, light-theme extended colors); goldens. (Reconciliation #250/#251/#254 shipped 2026-06-11; Home/Files-parity batch — inline actions, nav fix, Reserved breakdown row [Figma 2688:14610], animated arc, branded snackbars, light-mode card tokens — #307 shipped 2026-06-15.) | `docs/design-cache/home-figma-pending-tasks.md` | Figma edit access for `juandavidgaines@gmail.com` |

## Cross-Cutting Requirements

These apply to every feature — do not read separate specs for these, just follow them:

- **Reliability:** Uploads survive app kill and device restart. Never show blank screen for previously loaded data. Surface failures with actionable recovery.
- **Security:** All locally cached files encrypted at rest. Session tokens: short-lived in memory, long-lived encrypted on disk. No credentials in client code.
- **Offline:** Previously downloaded files remain accessible. Folder structure visible offline. All writes blocked when offline (no offline write queue in v1).
- **Data Durability:** Version history never auto-deleted from server. Local eviction removes cached bytes only (records retained). User-initiated deletion is the only permanent removal.
- **Performance:** Jank-free scrolling on 100+ items. Thumbnails load with placeholders (no layout shift). UI never blocks during heavy operations.

## Implementation Plan

The master plan lives in `docs/implementation-plan/` as split files for token efficiency:

| File | When to Load |
|---|---|
| `README.md` | Overview, step summary table, dependency graph, risk register |
| `wave-0-infrastructure.md` | Starting infra work (9 steps) |
| `wave-1-auth.md` | Starting auth (5 steps) |
| `wave-2-file-management.md` | Starting file CRUD + browse (5 steps) |
| `wave-3-sse-sync.md` | Starting real-time sync (3 steps) |
| `wave-4-upload-batch-camera.md` | Starting upload/batch/camera (7 steps) |
| `wave-5-version-conflict-preview.md` | Starting versioning/conflict/preview (6 steps) |
| `wave-6-polish.md` | Starting settings/storage/compat/perf (4 steps) |
| `appendices.md` | API coverage, platform work, spec-to-step mapping |

**Load only the wave you're working on.** Each step = one reviewable PR (~400-600 lines).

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
