---
name: review-299-quota-recovery
description: Key findings from the feature/quota-recovery-299 code review (S1+S3a+S3b). Patterns to carry forward to future upload-error branches.
metadata:
  type: project
---

PR #299 quota-recovery review completed 2026-06-15. Overall: PASS with two Should-fix items.

Key findings:
1. `dispatch()` double-launches: `confirmCancel()` already runs in `viewModelScope.launch`; the `dispatch()` helper spawns a SECOND `viewModelScope.launch` just to call `eventChannel.send`. Redundant but not broken (send is cheap). Should be inlined.
2. `QuotaDetails` is a `data class` with a `List<DeviceUploadGroup>` on `QuotaRecoveryState` — no `@Stable`/`toImmutableList()`. Fine for now (Compose compiler infers stability from `data class` fields that are themselves stable; `List<DeviceUploadGroup>` where `DeviceUploadGroup` is a `data class` with all-stable fields is treated as stable in practice). Not a bug.
3. `groupByDevice` progress formula: `accepted = (lastSuccessfulChunk + 1).coerceAtLeast(0)`. When `lastSuccessfulChunk == -1`, `accepted = 0` per device, so `progress = null` (queued). When all sessions on a device are queued (all -1), `accepted=0 && total>0` → null path is hit correctly. Clean.
4. `null details` fallback: `maybeShowQuotaRecovery` returns `false` when `details == null`, falling through to `toUploadUiText()` snackbar. Correct.
5. The `runCatching { it.source.close() }` in `enqueueBatchUpload` finally-block (FileBrowserViewModel:2280) is an existing pattern for resource cleanup — acceptable here because `close()` is not a suspending function and can't receive a CancellationException.

**Why:** Established pattern facts for future upload-branch reviews.
**How to apply:** In future quota/upload PRs, check `dispatch()` helper for double-launch pattern and check null-details fallback path specifically.
