---
name: ac-r5-2c-upload-worker
description: AC checklist for R5.2c UploadWorker (Android WorkManager) + BGTaskScheduler (iOS); 47 AC items across 10 sections; 2 ambiguous items flagged; 7 OOS guards
metadata:
  type: project
---

R5.2c acceptance checklist produced 2026-05-20. Output at `docs/acceptance/r5-2c-upload-worker.md`.

**47 total items** (excluding 2 ambiguous flags listed at the bottom).

Category breakdown:
- FUNCTIONAL: 29
- ARCH: 4
- SECURITY: 5 (SEC-001–003 + AC-R5-2c-043, -044, -045, -046, -047 in Section 9)
- LIFECYCLE / reliability cross-cutting: REL-001–004, DUR-001–002, OFF-001–002, PERF-001–002
- ERROR: 7 (ERR-001–007)
- A11Y: 1 (AC-R5-2c-014)
- OUT-OF-SCOPE: 7 (OOS-001–007)

**Sections:**
1. `BackgroundUploadScheduler` expect surface (commonMain) — AC-R5-2c-001–004
2. Android `UploadWorker` — AC-R5-2c-005–014
3. Android `BackgroundUploadScheduler` actual — AC-R5-2c-015–019
4. iOS `BGProcessingTaskRequest` actual — AC-R5-2c-020–025
5. `UploadRepository.resumeUpload(uploadId, masterKey)` refactor — AC-R5-2c-026–031
6. AndroidManifest + notification permission — AC-R5-2c-032–034
7. UI integration (FileBrowserViewModel progress source swap) — AC-R5-2c-035–038
8. Reliability gate (ADR-011 promise) — AC-R5-2c-039–042
9. Logout-during-upload security gate — AC-R5-2c-043–047

**Ambiguous items:**
- AC-R5-2c-028: upload() synchronisation contract (enqueue-and-return vs block-for-Worker)
- AC-R5-2c-044: clearWorkerKey vs cancelAllWorkByTag ordering

**Key source docs consumed:** plan §R5.2c, ADR-011, `WorkerMasterKeyProvider.kt`, `MasterKeyStore.kt`, `UploadRepository.kt`, `UploadRepositoryImpl.kt:77+`, `WorkManagerInfrastructureInstrumentedTest.kt`, spec-003, CLAUDE.md §Reliability/Security/Offline.

**Stacked on:** R5.2b (feature/r5-2b-worker-key-slot, now at 4edd80f). Related: [[ac_r5_2b_worker_key_slot]]
