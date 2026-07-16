---
name: ios-background-urlsession-migration
description: iOS background-URLSession migration (IosTransferSession base) — PR2 download decisions + reusable gotchas for PR3 (refresh) / PR4 (upload)
metadata:
  type: project
---

Multi-PR effort migrating iOS out-of-process transfers onto background `URLSession` on the
`IosTransferSession` base (PR1 = ee6f7d18, extract base + identifier-routed handleEvents bridge).

**Why:** in-process Ktor can't run while the app is suspended; a background-configured URLSession
gives immediate start AND real continuation (nsurlsessiond carries it through suspend/terminate +
relaunches on completion). **How to apply:** PR3=refresh, PR4=upload follow the same shape.

## PR2 (download, PR #360 → feature/ios-transfer-session-base) — key decisions
- **Reassociation via `NSURLSessionTask.taskDescription`** (`fileId|versionId`), NOT a
  `urlSessionTaskId` Room column. nsurlsessiond persists taskDescription WITH the task out of
  process → survives app death for free; `byFileId` finds the row on cold relaunch. Zero migration.
  **Reuse this for PR4 upload** instead of a schema change.
- **Landing bytes:** delegate moves the finished temp SYNCHRONOUSLY into the download cache's
  `.part` slot, then the engine calls `cacheStore.promotePartial` (atomic rename → `.bin`).
  Downloads store ciphertext at rest (ADR-019) so NO crypto in the delegate. **Never hand-roll the
  path** — always go through `IosFileDownloadCacheStore.partPathFor`/`binPathFor`. (ADR-036 moved
  the dir from `Documents/` to `AppSupport/<bundle-id>/`; a hand-rolled copy in `IosExportEngine`
  silently missed every cache hit until that PR collapsed it onto the shared builder.)
- **ARCH-001 fix (mandated in PR2):** `sessionIdentifier` is a public val on `IosTransferSession`;
  bridge resolves generically `koin.getAll<IosTransferSession>().firstOrNull { it.sessionIdentifier == id }`
  (no core→feature import). Each feature `bind IosTransferSession::class` in the platform DI module.
  NOTE-001 dup-identifier guard added. **koin-null path** (cold relaunch pre-initKoin) → invoke
  handler + return true (can't route generically without the graph; row stays DOWNLOADING, resume
  scan restarts it).
- **Resume-data DEFERRED** (documented gap): interrupted transfers RESTART with a fresh presigned
  URL, not offset-resume. Bundle real `resume(withResumeData:)` into a follow-up.
- **BGProcessingTask retained** only as the background wake; its handler drains via
  `engine.resumeInterrupted()` (starts URLSession tasks), no longer Ktor `resumeDownload`.

## Reusable iOS test gotchas (cost real build cycles)
- **K/N backtick test names CANNOT contain a comma** — `fun \`a, b\`()` → compile error "Name
  contains illegal characters: ','". Rephrase without commas for iosSimulatorArm64Test.
- **iosTest + commonTest compile into ONE test binary** for iosSimulatorArm64Test — top-level fakes
  with the same FQN collide across the source sets even when commonTest's is `private` and iosTest's
  is `internal` ("Redeclaration"). Name iosTest fakes distinctly (I used `Url*` prefixes:
  `UrlDownloadCacheStore`, `UrlDiskSpaceProbe`, `urlQueuedRow`).
- **The test host's container is NOT a clean app container.** Under `iosSimulatorArm64Test`,
  `NSDocumentDirectory` already contains simulator system-daemon droppings — observed:
  `AMDSQLite.db.0` (+ `-shm`/`-wal`), `com.apple.businessservicesd`,
  `com.apple.springboard.appLibrary`. Any test asserting a directory is empty/exact-contents WILL
  fail for reasons unrelated to the code. Assert a **delta** (snapshot → exercise the real stores →
  diff) instead; it's immune to the droppings and is the stronger assertion anyway.

## LOC-gate reality
A cohesive two-route background-transfer migration is intrinsically ~500+ production LOC (engine +
session + delegate). PR2 landed at **573** after full comment-trimming — over the 500 hard max.
`scripts/pr-size-check.sh` excludes tests. When a background-transfer PR blows the gate, the natural
split is: core (start + background-continue + completion + ARCH-001) vs. interruption-recovery layer
(resume scan + activeKeys guard + live progress + resume-data). Flag transparently; don't gut the
`activeKeys` double-start guard just to hit the number.
