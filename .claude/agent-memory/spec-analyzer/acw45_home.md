---
name: acw45-home
description: 50 ACs for W4.5 Home dashboard (net-new feature module); 3 GAPs flagged (StorageUsageDto missing breakdown field, HomeRoute missing, FoldioBrandTopBar trailing-slot API unverified); output at docs/acceptance-criteria/AC-W45-home.md
metadata:
  type: project
---

50 AC items across module structure, domain, data, DI, presentation, surfaces, state handling, nav rewire, responsive variants, strings, goldens, ViewModel unit tests, and cross-cutting.

**Why:** W4.5 is the first net-new user-visible surface after R3+R4 merged.

**How to apply:** Reference this when Phase 3 (CODE) or Phase 7 (ACCEPTANCE) agents start W4.5. The 3 GAPs must be resolved by shared-dev before Phase 3 starts.

## Key findings

- `StorageUsageDto` has only 3 fields (no `breakdown: Map<FileKind, Long>`). Backend API doc shows 5 fields. GAP-W45-home-001.
- `HomeRoute` does not exist in `Routes.kt`. Must be added. GAP-W45-home-002.
- `FileRepository.getRecents()` and `getStorageUsage()` already exist — `HomeRepositoryImpl` can delegate directly, avoiding duplicate Ktor calls.
- `StorageApiService` is already registered in `fileManagementModule`; `homeModule` must reference it via `get()`, not re-register.
- `FoldioBottomBar.kt` currently has 3 tabs (Files / Recents / Settings). W4.5 adds Home as first tab → 4 tabs.
- Recents strip in Home is a fixed `List<Item>` (limit=10), NOT `PagingData` — so the paging screenshot limitation (feedback_paging3_screenshot_limitation) does not strictly apply; a populated golden is feasible (AC-W45-home-039, P2).
- AC count: 50. Gap count: 3 (none are spec contradictions; all are missing-field / missing-route implementation gaps). Output: docs/acceptance-criteria/AC-W45-home.md.

[[upgr4_sse_typed_payloads]] — R4 SSE retrofit (precondition of W4.5 SyncStatus flow)
