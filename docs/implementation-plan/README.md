# Foldio Implementation Plan -- Index

> **⚠️ Superseded notice (2026-05-11):** Most of this plan has been retrofitted by **`replan-2026-05-07.md`** following the 2026-05-07 backend rewrite (zero-knowledge auth, per-chunk encryption, `/items` → `/files` path migration, typed SSE, removed `/fork`). For current work, read the **replan first**. The wave files below remain as historical record only.
>
> | Original wave | Status | See instead |
> |---|---|---|
> | wave-1-auth.md | Superseded | R1 + R2 in `replan-2026-05-07.md` |
> | wave-2-file-management.md | Superseded | R3 |
> | wave-3-sse-sync.md | Superseded | R4 |
> | wave-4-upload-batch-camera.md | Superseded | R5 |
> | wave-5-version-conflict-preview.md | Rewritten | W5' |
> | wave-6-polish.md | Adapted | W6 |
>
> `docs/inconsistency-report.md` (2026-04-09) was a pre-replan artifact and has been removed; its findings were consumed by the replan.

> **Created:** 2026-04-09 | **Updated:** 2026-04-13 | **Agents:** 8 | **Specs:** 16 | **Steps:** 46 (39 code + 7 reviews)

**Load only the wave you're working on.** This index gives the overview; each wave file has full step details.

## Files

| File | What | When to Load |
|------|------|-------------|
| `wave-0-infrastructure.md` | 9 steps: domain primitives, deps, encryption, DB, data utils, DI, design system, presentation utils, nav | Starting infra work |
| `wave-1-auth.md` | 5 steps: auth API, token storage, login/register UI, onboarding, DI | Starting auth |
| `wave-2-file-management.md` | 5 steps: file API (full CRUD), browser UI, CRUD dialogs, search/recents, DI | Starting file management |
| `wave-3-sse-sync.md` | 3 steps: SSE domain, SSE platform actuals, sync integration | Starting real-time sync |
| `wave-4-upload-batch-camera.md` | 7 steps: upload API, state machine, workers, UI, batch, share/export, camera | Starting upload |
| `wave-5-version-conflict-preview.md` | 6 steps: versioning, conflict, version UI, conflict UI, image/PDF, video/audio | Starting versioning |
| `wave-6-polish.md` | 4 steps: settings, storage, adaptive layouts, perf audit | Starting polish |
| `appendices.md` | API coverage, platform work inventory, spec-to-step mapping | Reference lookups |

## Guiding Principle

**Every step = one reviewable PR.** ~400-600 lines max. Each step compiles before the next begins. Full review at wave boundaries.

## Dependency Graph

```
Wave 0 (Infra) -> Wave 1 (Auth) -> Wave 2 (File Mgmt) -> Wave 3 (SSE) -> Wave 4 (Upload+Batch) -> Wave 5 (Version+Conflict+Preview) -> Wave 6 (Polish)
                                                    \                        ^
                                                     \-> Wave 4 (Upload) -->/
```

> Wave 3 (SSE) and Wave 4 (Upload) both depend on Wave 2. Wave 4 also needs Wave 3 for batch-op progress events. Wave 5 depends on Wave 4 (upload creates versions, conflict at upload-complete).

## Critical Path

```
0.1 -> 0.4 -> 0.5 -> 0.6 -> 1.1 -> 1.2 -> 2.1 -> 4.1 -> 4.2 -> 5.2
```

Everything off this path (SSE, preview, camera, settings, storage, compatibility) can absorb delays.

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
| **2.1** | File management domain & API (full CRUD) | shared-dev | 1.2, 0.4 | -- | L |
| **2.2** | File browser UI (browse & navigate) | designer, presentation | 2.1, 0.7 | -- | M |
| **2.3** | File CRUD UI (create, rename, move, delete) | presentation | 2.1, 2.2 | 2.4 | M |
| **2.4** | Search & recents UI | presentation | 2.1 | 2.3 | S |
| **2.5** | File management DI & wiring | shared, presentation | 2.1-2.4 | -- | S |
| **2.R** | Wave 2 review | reviewers | 2.1-2.5 | -- | -- |
| **3.1** | SSE domain & client | shared-dev | 1.2 | -- | M |
| **3.2** | SSE platform actuals | android, ios | 3.1 | -- | M |
| **3.3** | SSE integration & sync wiring | shared, presentation | 3.1-3.2, Wave 2 | -- | S |
| **3.R** | Wave 3 review | reviewers | 3.1-3.3 | -- | -- |
| **4.1** | Upload domain & API | shared-dev | 2.1 | -- | M |
| **4.2** | Upload state machine & cache | shared-dev | 4.1, 0.3 | -- | L |
| **4.3** | Background upload workers | android, ios | 4.2 | 4.4 | L |
| **4.4** | Upload & download UI | designer, presentation | 4.2 | 4.3 | M |
| **4.5** | Batch operations | shared, presentation | 2.1-2.3, 3.1 | 4.6 | S |
| **4.6** | Share / export | android, ios, presentation | 4.2 | 4.5 | S |
| **4.7** | Camera capture | android, ios, presentation | 4.1 | 4.5-4.6 | M |
| **4.R** | Wave 4 review | reviewers | 4.1-4.7 | -- | -- |
| **5.1** | Version domain & API | shared-dev | 4.2 | 5.5 | S |
| **5.2** | Conflict detection & resolution | shared-dev | 5.1, 4.2 | 5.3 | M |
| **5.3** | Version history UI | designer, presentation | 5.1 | 5.2 | M |
| **5.4** | Conflict resolution UI | designer, presentation | 5.2 | 5.5 | S |
| **5.5** | Image & PDF preview | android, ios, presentation | 4.2 | 5.1-5.4 | M |
| **5.6** | Video & audio preview | android, ios, presentation | 5.5 | -- | M |
| **5.R** | Wave 5 review | reviewers | 5.1-5.6 | -- | -- |
| **6.1** | User settings | shared, presentation | 1.2, 3.1 | 6.2-6.3 | S |
| **6.2** | Storage management | shared, android, ios, presentation | 4.2 | 6.1, 6.3 | M |
| **6.3** | Device compatibility | presentation | 2.2, 5.5 | 6.1-6.2 | S |
| **6.4** | Performance audit | reviewers | all | 6.1-6.3 | -- |
| **6.R** | Wave 6 final review | all | 6.1-6.4 | -- | -- |

## Parallelism Map

| Wave | shared-dev | presentation-dev | android-dev | ios-dev |
|------|-----------|------------------|-------------|---------|
| **0** | 0.1->0.2->0.4->0.5->0.6 | 0.7->0.8->0.9 | 0.3->0.4 | 0.3->0.4 |
| **1** | 1.1->1.2->1.5 | 1.3->1.4 | 1.2 | 1.2 |
| **2** | 2.1->2.5 | 2.2->2.3, 2.4 | -- | -- |
| **3** | 3.1->3.3 | 3.3 | 3.2 | 3.2 |
| **4** | 4.1->4.2->4.5 | 4.4 | 4.3+4.6+4.7 | 4.3+4.6+4.7 |
| **5** | 5.1->5.2 | 5.3->5.4 | 5.5->5.6 | 5.5->5.6 |
| **6** | 6.1 | 6.3 | 6.2 | 6.2 |

## Risk Register

| # | Risk | Severity | Step | Mitigation |
|---|------|----------|------|------------|
| R1 | Token rotation race -> account lockout | **HIGH** | 1.2 | Mutex-serialized refresh |
| R2 | Encryption retrofit | **HIGH** | 0.3 | Built before any data storage |
| R3 | iOS background upload lifecycle | **HIGH** | 4.3 | Deep platform-specific actual |
| R4 | Fork endpoint ambiguity | **MEDIUM** | 5.2 | Build against API docs, graceful fallback |
| R5 | SSE 5-min event window | **MEDIUM** | 3.1 | Full-sync throttle |
| R6 | 409 ACTIVE_UPLOAD vs VERSION_CONFLICT | **MEDIUM** | 2.3 | Distinguish by error code; ACTIVE_UPLOAD testable only after Wave 4 |
| R7 | Offline write gate race | **LOW** | 2.2 | StateFlow.value sync read |

## Pipeline Protocol

```
1. PLAN    -> spec-analyzer -> acceptance checklist
2. DESIGN  -> designer -> Figma screens -> design cache
3. CODE    -> dev agents (worktree-isolated)
4. BUILD   -> ./gradlew :composeApp:assembleDebug
5. REVIEW  -> code-reviewer + acceptance-verifier (at wave boundaries)
6. FIX     -> targeted fixes -> re-review
```
