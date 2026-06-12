# Foldio — AI-Assisted Development Case Study

> A solo developer, driving AI agents, built a cross-platform KMP file-management app
> (Android + iOS), a Spring Boot backend, and a full Figma design system in ~3 months.
> This document captures the scale, the traditional-team equivalent, and the progress so far.

**Snapshot date:** 2026-06-12
**Author:** juandavidgaines@gmail.com
**Scope:** Foldio app (KMP) + `foldioserver` (Spring Boot/Kotlin) + Figma design system

---

## 1. What Foldio is

Foldio is a Kotlin Multiplatform file-management app for Android and iOS with a shared
Compose Multiplatform UI. Users upload, organize, preview, version, and sync files across
devices with offline access and conflict resolution.

This is **not** a CRUD app. The features that dominate the engineering cost are the hard ones:

- **Chunked, resumable uploads** that survive app kill and device restart
- **SSE real-time multi-device sync**
- **Optimistic Concurrency Control (OCC)** conflict detection + resolution
- **Offline-first** with encryption at rest (SQLCipher + Android Keystore / iOS Keychain)
- **Biometric unlock** with a master-key wrap pattern
- **File versioning** (server-side history never auto-deleted)
- **Background work surviving process death** (WorkManager / BGTaskScheduler — iOS 26 `BGContinuedProcessingTask`)
- **JWT auth** with short-lived in-memory + long-lived encrypted-on-disk tokens
- **S3-backed backend** with full upload-flow orchestration

These are exactly the areas where real teams lose months to edge cases that only surface
on real devices.

---

## 2. Lines of code so far

Measured 2026-06-12, excluding build artifacts. **Real product code is separated from tests,
docs, and AI-tooling scaffolding** (the `.claude/` skills folder alone holds 3,328 `.kt`
example files — agent tooling, not the app — and is excluded from product totals).

### Foldio app (KMP)

| Source set | Files | LOC |
|---|---:|---:|
| commonMain (shared logic + Compose UI) | 465 | 57,582 |
| androidMain (`actual` impls) | 51 | 6,234 |
| iosMain (`actual` impls) | 42 | 6,276 |
| Swift (iosApp entry point) | — | 127 |
| **Production subtotal** | **558** | **~70,200** |
| Test code (commonTest etc.) | 143 | 35,989 |
| Gradle / build scripts | — | 3,257 |
| Docs / specs / ADRs (markdown) | — | 50,763 |

### Backend (`foldioserver`, Spring Boot / Kotlin)

| Type | Files | LOC |
|---|---:|---:|
| Production Kotlin | 172 | 10,037 |
| Test Kotlin | 100 | 18,058 |
| Resources (yaml / sql) | — | 722 |
| Docs | — | 1,205 |

### Totals

| Category | LOC |
|---|---:|
| **Production code** (app + server + Swift) | **~80,400** |
| **Test code** | **~54,000** |
| **Production + test** | **~134,500** |
| Specs, ADRs, design-cache, plan docs | ~52,000 |
| Figma design system | full (auth, home, files, search, recents, sync, settings, edge cases) — also AI-built |

**Notable quality signal:** the backend has **~1.8× more test code than production code**
(18,058 vs 10,037). That is well above typical MVP discipline.

---

## 3. Timeline & activity

| | Server (`foldioserver`) | App (Foldio) |
|---|---|---|
| First commit | 2026-03-18 | 2026-04-07 |
| Latest commit | 2026-06-11 | 2026-06-12 |
| Calendar span | ~12.5 weeks (~3 months) | ~9.5 weeks (~2.2 months) |
| Total commits | 117 | 415 |
| Active commit days | 35 | 32 |

Built **essentially solo, driving AI agents** — and that includes the Figma design, the
backend, *and* the cross-platform app. Total program: **~3 months**.

---

## 4. The traditional-team equivalent (without AI)

### A realistic "cell" / squad to build this

| Role | Count | Why |
|---|---:|---|
| Product Manager | 1 | Specs, acceptance criteria, prioritization |
| Designer (UX/UI) | 1 | Full Figma design system + screens |
| Mobile / KMP engineers | 2 | Shared + Compose UI + Android platform |
| iOS specialist | 1 | BGTask, Keychain, Xcode/CocoaPods, SQLCipher pods |
| Backend engineers | 2 | Spring Boot, S3, SSE, auth, conflict / OCC |
| QA | 1 | Device-matrix testing of crypto / upload / sync |
| **Total** | **~8** | |

### Time estimate without AI

At a sustainable rate for complex greenfield product code (~4–5k finished, tested, reviewed
production LOC per engineer per month — most "writing" is design, debugging, integration,
rework), with ~134k LOC of code plus a from-scratch design system, specs, and the brutal
device-testing tail:

- **~7–10 months calendar (≈ 8) for that 8-person squad**
- **≈ 55–70 person-months (~5–6 person-years) of effort**

**Caveat (both directions):** AI-generated Kotlin tends to be more verbose than a human
would write, which inflates raw LOC. But the test coverage, ADR discipline, and 5-phase
review rigor here are *above* typical MVP quality, which pushes the human estimate back up.
These roughly cancel.

---

## 5. Progress with AI — the comparison

| Approach | Effort |
|---|---|
| Traditional squad | ~8 people × ~8 months ≈ **60+ person-months** |
| You + AI | ~1 person × ~3 months ≈ **3 person-months** |

- **~20× reduction in human effort.**
- In calendar terms: what an 8-person squad needs ~8 months for was compressed into ~3 months.
- A solo human *without* AI would realistically not finish this in under a couple of years.

### Why the progress is strong (beyond volume)

The signal that matters most isn't the 134k LOC — it's the **rigor**:

- High test-to-prod ratio (1.8× on the server)
- 16 spec sections, ADRs, and deviation tracking
- A real **device-test discipline** that caught genuinely subtle production bugs the static
  pipeline (code review + goldens + acceptance checks) could *not*:
  - cancelled-scope reschedule drops (BGTask expiration handler)
  - in-memory-store process-death traps
  - SSE teardown on every upstream tick (`combine` → `flatMapLatest` without `distinctUntilChanged`)
  - global request-timeout killing large downloads + zombie DOWNLOADING rows

That's senior-level output sustained over 3 months by one person.

### The real limiter going forward

It isn't generation speed. It's that **crypto / upload / sync bugs only show up on real
devices**, and that verification loop is the one part AI can't fully collapse — a human still
has to drive the device-matrix testing. That's already reflected in the project's memory log.

---

## 6. Method notes

- **AI did the design too:** the Figma design system was AI-built, then read by dev agents via
  a local design cache (zero Figma MCP calls during coding).
- **8-agent pipeline:** PLAN → DESIGN → CODE (parallel: shared / android / ios / presentation)
  → REVIEW + AUDIT → EXTERNAL REVIEW → ACCEPTANCE, with fix loops.
- **Two repos, one product:** the server (`foldioserver`) was started ~3 weeks before the app,
  giving the client a stable API contract to build against.

---

*Numbers are a snapshot as of 2026-06-12 and use LOC as a rough proxy; they are meant to convey
scale and the AI-leverage multiple, not to be precise effort accounting.*
