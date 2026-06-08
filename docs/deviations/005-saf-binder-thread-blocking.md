# Deviation 005 — SAF binder-thread `runBlocking` in `ExternalEditCoordinator.*Blocking`

**Status:** Active (since 2026-06-03)
**Supersedes:** CLAUDE.md cross-cutting "Reliability" rule (no `runBlocking` in production) and the `kmp-coroutines` skill's blanket prohibition, _for this single concentrated API surface only_.
**Related ADRs:** ADR-020 (External Edit via SAF DocumentsProvider)
**Filed by:** EXT-013 fix loop on PR #198 (external review on `feature/w5-prime-preview-pivot-conflict-ui`).

## Context

`FoldioDocumentsProvider` exposes vault entries to external editors via Android's [Storage Access Framework](https://developer.android.com/guide/topics/providers/document-provider). The OS instantiates the provider, then invokes its `queryRoots` / `queryDocument` / `openDocument` callbacks **synchronously** on a binder thread — the platform contract expects a `Cursor` or `ParcelFileDescriptor` returned from the same call frame. There is no suspend variant of `DocumentsProvider`, no async completion handler, and no callback API the SDK exposes to defer the response.

The coordinator work the provider needs to invoke (`cachedItem`, `cachedVersion`, `decryptToTemp`, `decryptToTempForVersion`) is `suspend` because:

- `cachedItem` may issue a network refetch (`fileRepository.refreshItem`) on cache miss — see `ExternalEditCoordinator.kt:89`.
- `decryptToTemp` always calls `freshItemForOpen` (a network round-trip) before reading `currentVersionId` to close the restore-then-edit race in #178 — see `ExternalEditCoordinator.kt:185`.
- `decryptToTempForVersion` runs `resolvePlaintext` which may fall back to a presigned-URL fetch on cache miss — see `ExternalEditCoordinator.kt:294`.
- `decryptToTemp` and `decryptToTempForVersion` hold a per-doc `Mutex` over the IO write of the decrypted temp file — see `ExternalEditCoordinator.kt:236` / `ExternalEditCoordinator.kt:493`.

The previous implementation embedded three `runBlocking { … }` calls directly inside `FoldioDocumentsProvider.queryDocument` and `FoldioDocumentsProvider.openDocument` (PR #198 — review surfaced as EXT-013 P0).

## Decision

**Concentrate all unavoidable blocking calls into a single deliberate API surface on `ExternalEditCoordinator`** — the `*Blocking()` variants (`cachedItemBlocking`, `cachedVersionBlocking`, `decryptToTempBlocking`, `decryptToTempForVersionBlocking`). The provider invokes those non-suspend methods directly and contains **zero** `runBlocking` calls; the `kotlinx.coroutines.runBlocking` import is gone from `FoldioDocumentsProvider.kt`.

Each `*Blocking()` variant carries `@Suppress("BlockingMethodInNonBlockingContext")` and a class-level comment block (see the `region SAF binder-thread blocking entry points` in `ExternalEditCoordinator.kt`) documenting that:

1. They are intended for SAF callbacks only — no other caller in the codebase should reach them.
2. They dispatch the suspend body onto `dispatchers.io` (`runBlocking(dispatchers.io) { … }`) so the binder thread joins on an IO-dispatched coroutine, not a main-equivalent one.
3. The Coordinator's existing internal timeouts (HTTP client RTT bounds + Room reads + `freshItemForOpen`'s single-shot fallback) are what bound the wait — no separate `withTimeout` wrapper is layered on, to avoid masking a server-side issue with a misleading client-side timeout.

## Rationale

1. **There is no suspend SAF surface.** `android.provider.DocumentsProvider` is fundamentally synchronous. Returning a placeholder `Cursor` and `notifyChange` later is not a valid pattern for `queryDocument` (callers expect a row count immediately); `openDocument` MUST return a `ParcelFileDescriptor` or throw `FileNotFoundException`. The blocking IS the contract.
2. **Concentrating the blocking is honest.** A single `runBlocking` site that is clearly marked, documented, and lint-suppressed is significantly easier to audit than three scattered ones in the provider. Future readers immediately see the API surface and understand it's deliberate.
3. **The binder thread is not the main thread.** Android dispatches SAF callbacks on a dedicated binder thread pool. Blocking that thread cannot ANR the host app's UI directly — but it CAN block the SAF caller (the external editor) and, under sustained IO stall, exhaust the binder pool. The Coordinator's existing timeouts bound this risk.
4. **The CLOSE listener already routes through a non-binder thread.** The provider's `callbackHandler` (a dedicated `HandlerThread`) handles `openDocument`'s close listener, so the `captureNewVersion` fire-and-forget launch and the temp wipe never re-enter the binder pool. That existing precedent shows the provider has the discipline to keep work off binder threads where the SAF contract allows it.

## Out of scope of this deviation

- **Direct use of `kotlinx.coroutines.runBlocking` elsewhere in production.** Still prohibited by CLAUDE.md and `kmp-coroutines`. This deviation covers ONLY the four named `*Blocking()` methods on `ExternalEditCoordinator`.
- **iOS side.** iOS uses `UIDocumentInteractionController` / `UIActivityViewController` (and FAILED stubs for `view()` / `download()` — see Deviation 004); there is no equivalent SAF binder-thread call path on iOS.

## Verification

- `grep -rn "runBlocking" composeApp/src/androidMain` should match the four `*Blocking` declarations in `ExternalEditCoordinator.kt` and nothing else in `composeApp/src/androidMain` production sources.
- `FoldioDocumentsProvider.kt` carries no `kotlinx.coroutines.runBlocking` import.
- `ExternalEditInstrumentedTest` exercises `cachedItemBlocking` / `decryptToTempBlocking` / `decryptToTempForVersionBlocking` end-to-end via the provider URIs (the test invokes SAF queries, not the coordinator directly, so the binder-thread bridge is part of the assertion path).

## Reversal criteria

This deviation would be reversed if:

1. Android adds a suspend-variant `DocumentsProvider` API (or a callback-based completion handler).
2. The SAF dependency is dropped in favor of a different external-editor channel (e.g., a long-running content provider with a cursor-loader pattern, or a `UIDocumentPicker`-style intent that doesn't require synchronous query response).
3. The provider stops needing per-call network work — e.g., if Edit becomes strictly offline-only and `freshItemForOpen` / `loadPlaintext` are removed from the open path. (Pure Room reads under a coroutine still want a non-blocking bridge, but the architectural risk profile becomes much lower.)

None are anticipated in the v1 roadmap.
