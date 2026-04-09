# Foldio Implementation Plan -- Index

> **Created:** 2026-04-09 | **Agents:** 8 | **Specs:** 16 | **Steps:** 40 (33 code + 7 reviews)

**Load only the wave you're working on.** This index gives the overview; each wave file has full step details.

## Files

| File | What | When to Load |
|------|------|-------------|
| `wave-0-infrastructure.md` | 9 steps: domain primitives, deps, encryption, DB, data utils, DI, design system, presentation utils, nav | Starting infra work |
| `wave-1-auth.md` | 5 steps: auth API, token storage, login/register UI, onboarding, DI | Starting auth |
| `wave-2-browse-sse.md` | 7 steps: SSE client, SSE actuals, file API, browser UI, search, integration | Starting browse/sync |
| `wave-3-upload-write.md` | 8 steps: upload API, state machine, workers, UI, CRUD, batch, camera | Starting upload |
| `wave-4-version-conflict-preview.md` | 7 steps: versioning, conflict, version UI, conflict UI, image/PDF, video/audio | Starting versioning |
| `wave-5-polish.md` | 5 steps: settings, storage, adaptive layouts, perf audit | Starting polish |
| `appendices.md` | API coverage, platform work inventory, spec-to-step mapping | Reference lookups |

## Guiding Principle

**Every step = one reviewable PR.** ~400-600 lines max. Each step compiles before the next begins. Full review at wave boundaries.

## Dependency Graph

```
Wave 0 (Infra) -> Wave 1 (Auth) -> Wave 2 (Browse+SSE) -> Wave 3 (Upload+Write) -> Wave 4 (Version+Conflict+Preview) -> Wave 5 (Polish)
```

## Critical Path

```
0.1 -> 0.4 -> 0.5 -> 0.6 -> 1.1 -> 1.2 -> 2.1 -> 2.3 -> 3.1 -> 3.2 -> 4.2
```

Everything off this path (preview, camera, settings, storage, compatibility) can absorb delays.

## Step Summary Table

| Step | Feature | Agents (CODE) | Depends On | Parallel With | Size |
|------|---------|---------------|------------|---------------|------|
| **0.1** | Error handling & domain primitives | shared-dev | -- | -- | S |
| **0.2** | Gradle dependencies | shared-dev | -- | 0.1 | S |
| **0.3** | Encryption infrastructure | shared, android, ios | 0.1 | 0.2 | M |
| **0.4** | Networking & database | shared, android, ios | 0.1, 0.2 | 0.3 | M |
| **0.5** | Data layer utilities (dispatchers, pagination, test) | shared-dev | 0.1, 0.4 | 0.3 | S |
| **0.6** | DI & app init | shared, android, ios | 0.1-0.5 | 0.7 | S |
| **0.7** | Design system | designer, presentation | -- | 0.3-0.6 | M |
| **0.8** | Presentation utilities (ObserveAsEvents, UiText) | presentation, shared | 0.1, 0.7 | 0.6 | S |
| **0.9** | Navigation scaffold | presentation | 0.7, 0.8 | -- | S |
| **0.R** | Wave 0 review | reviewers | 0.1-0.9 | -- | -- |
| **1.1** | Auth domain & API | shared-dev | 0.4 | -- | M |
| **1.2** | Token storage & interceptor | shared, android, ios | 1.1, 0.3 | 1.3 | M |
| **1.3** | Auth UI: login & register | designer, presentation | 1.1, 0.6 | 1.2 | M |
| **1.4** | Auth UI: onboarding & reset | designer, presentation | 1.3 | -- | S |
| **1.5** | Auth DI & integration | shared, presentation | 1.1-1.4 | -- | S |
| **1.R** | Wave 1 review | reviewers | 1.1-1.5 | -- | -- |
| **2.1** | SSE domain & client | shared-dev | 1.2 | 2.3 | M |
| **2.2** | SSE platform actuals | android, ios | 2.1 | 2.3 | M |
| **2.3** | File management domain & API | shared-dev | 1.2, 0.4 | 2.1 | L |
| **2.4** | File browser UI | designer, presentation | 2.3, 0.6 | 2.2 | M |
| **2.5** | Search & recents UI | presentation | 2.3 | 2.4 | S |
| **2.6** | Sync DI & integration | shared, presentation | 2.1-2.5 | -- | S |
| **2.R** | Wave 2 review | reviewers | 2.1-2.6 | -- | -- |
| **3.1** | Upload domain & API | shared-dev | 2.3 | -- | M |
| **3.2** | Upload state machine & cache | shared-dev | 3.1, 0.3 | -- | L |
| **3.3** | Background upload workers | android, ios | 3.2 | 3.4 | L |
| **3.4** | Upload & download UI | designer, presentation | 3.2 | 3.3 | M |
| **3.5** | File write ops (CRUD) | shared, presentation | 2.3, 3.1 | 3.3-3.4 | M |
| **3.6** | Batch operations | shared, presentation | 3.5, 2.1 | 3.7 | S |
| **3.7** | Camera capture | android, ios, presentation | 3.1 | 3.5-3.6 | M |
| **3.R** | Wave 3 review | reviewers | 3.1-3.7 | -- | -- |
| **4.1** | Version domain & API | shared-dev | 3.2 | 4.5 | S |
| **4.2** | Conflict detection & resolution | shared-dev | 4.1, 3.2 | 4.3 | M |
| **4.3** | Version history UI | designer, presentation | 4.1 | 4.2 | M |
| **4.4** | Conflict resolution UI | designer, presentation | 4.2 | 4.5 | S |
| **4.5** | Image & PDF preview | android, ios, presentation | 3.2 | 4.1-4.4 | M |
| **4.6** | Video & audio preview | android, ios, presentation | 4.5 | -- | M |
| **4.R** | Wave 4 review | reviewers | 4.1-4.6 | -- | -- |
| **5.1** | User settings | shared, presentation | 1.2, 2.1 | 5.2-5.3 | S |
| **5.2** | Storage management | shared, android, ios, presentation | 3.2 | 5.1, 5.3 | M |
| **5.3** | Device compatibility | presentation | 2.4, 4.5 | 5.1-5.2 | S |
| **5.4** | Performance audit | reviewers | all | 5.1-5.3 | -- |
| **5.R** | Wave 5 final review | all | 5.1-5.4 | -- | -- |

## Parallelism Map

| Wave | shared-dev | presentation-dev | android-dev | ios-dev |
|------|-----------|------------------|-------------|---------|
| **0** | 0.1->0.2->0.4->0.5->0.6 | 0.7->0.8->0.9 | 0.3->0.4 | 0.3->0.4 |
| **1** | 1.1->1.2->1.5 | 1.3->1.4 | 1.2 | 1.2 |
| **2** | 2.1->2.3->2.6 | 2.4->2.5 | 2.2 | 2.2 |
| **3** | 3.1->3.2->3.5->3.6 | 3.4 | 3.3+3.7 | 3.3+3.7 |
| **4** | 4.1->4.2 | 4.3->4.4 | 4.5->4.6 | 4.5->4.6 |
| **5** | 5.1 | 5.3 | 5.2 | 5.2 |

## Risk Register

| # | Risk | Severity | Step | Mitigation |
|---|------|----------|------|------------|
| R1 | Token rotation race -> account lockout | **HIGH** | 1.2 | Mutex-serialized refresh |
| R2 | Encryption retrofit | **HIGH** | 0.3 | Built before any data storage |
| R3 | iOS background upload lifecycle | **HIGH** | 3.3 | Deep platform-specific actual |
| R4 | Fork endpoint ambiguity | **MEDIUM** | 4.2 | Build against API docs, graceful fallback |
| R5 | SSE 5-min event window | **MEDIUM** | 2.1 | Full-sync throttle |
| R6 | 409 ACTIVE_UPLOAD vs VERSION_CONFLICT | **MEDIUM** | 3.5 | Distinguish by error code |
| R7 | Offline write gate race | **LOW** | 2.4 | StateFlow.value sync read |

## Pipeline Protocol

```
1. PLAN    -> spec-analyzer -> acceptance checklist
2. DESIGN  -> designer -> Figma screens -> design cache
3. CODE    -> dev agents (worktree-isolated)
4. BUILD   -> ./gradlew :composeApp:assembleDebug
5. REVIEW  -> code-reviewer + acceptance-verifier (at wave boundaries)
6. FIX     -> targeted fixes -> re-review
```
