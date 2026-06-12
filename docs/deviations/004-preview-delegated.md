# Deviation 004 — File preview delegated to third-party apps

**Status:** Active (since 2026-06-02; scope narrowed 2026-06-12 — see Decision)
**Supersedes:** `docs/spec-sections/004-file-preview-spec.md`
**Related ADRs:** ADR-020 (External Edit via SAF DocumentsProvider), ADR-022 (Download vs View cache)
**Filed by:** W5' Preview pivot + Conflict UI work (PR #198)
**Tracking issues closed:** #165 (past-version View), #172 (past-version Download), #179 (single-tap file → open)

## Context

`docs/spec-sections/004-file-preview-spec.md` §4.2 originally specified: *"Render images, PDFs, video, and audio natively within the app"* with in-app pinch-to-zoom, multi-page PDF pagination, video/audio playback controls, and a fallback to external apps for unsupported types.

The W5' wave was the first time this surface entered active implementation. During planning the team chose to **delegate ALL preview to third-party apps** rather than build in-app viewers per file type, mirroring the existing External Edit flow (ADR-020).

## Decision

Foldio does **not** ship an in-app preview surface. File-open actions delegate to the platform handler via the `ExternalEditor` interface (now: `edit()` + `view()` + `download()`).

> **Scope narrowed 2026-06-12 (#181).** Home/Recents single-tap **no longer delegates** — it now navigates to the file's containing folder in **Files** (`NavigateToFile` / `NavigateToItem` → `FileBrowserRoute(openParentId)`). The delegation under this deviation now applies to: **FileBrowser single-tap** on a file, the Versions screen's **View** action, and the Versions screen's **Download** action. External Edit remains reachable on Home/Recents via the long-press actions sheet.

On Android: `ACTION_VIEW` intent over a SAF DocumentsProvider URI (read-only grant, no `FLAG_SUPPORTS_WRITE`) for `view()`; SAF `ACTION_CREATE_DOCUMENT` save-as flow for `download()`. The provider streams plaintext via the cache-hit path or the R5.4 decrypt-on-download path with per-version DEK unwrap (ADR-023). Past versions use a composite doc-id `"$fileId#$versionId"` so the provider resolves the requested version, not always current.

On iOS: `ExternalEditor.view()` / `download()` return `FAILED` stubs (parity gap, follow-up tracked). The UI surfaces a "not available on iOS yet" snackbar.

## Rationale

1. **Zero-knowledge constraint.** Plaintext renders only inside a temp file generated on-demand by the SAF provider. An in-app viewer would mean piping decrypted bytes through more Compose composables — more surface for plaintext to persist (recompositions, scroll caches, savedInstanceState, video frame buffers).
2. **Parity with Edit.** The Edit flow (ADR-020) already delegates. View + Download are conceptually identical: both want to give the user their plaintext file in a system-recognized way. Adding two more `ExternalEditor` methods is mechanically the same work as adding `edit()` was.
3. **Engineering cost vs UX gain.** Building a quality in-app PDF pager, image gallery, and video/audio player would be weeks of work and a perpetual maintenance burden (PDF rendering libraries are notoriously fragile; video codecs vary by device). Platform handlers are already best-in-class for those file types.
4. **Third-party app ecosystem.** Android users typically have specialized viewers installed (Adobe Acrobat, Google Photos, VLC, etc.) that outperform a generic in-app viewer.

## Acceptance criteria — what carries over and what drops

### Carries over (still required)

- **Decrypt-on-access** — files are decrypted only when the user actively opens them (still true via cache hit / R5.4 path).
- **Offline cached files work** — if a file is already in the cache (Edit previously, or via the offline-cache for `availableOffline=true` items), `view()` and `download()` work without a network round-trip.
- **Past versions accessible** — the version history screen now opens past versions via `ExternalEditor.view()` with the explicit `versionId`. Past-version Download also works via SAF save-as.
- **MIME type handling** — provider reports the correct MIME type so the platform chooser surfaces appropriate viewers.

### Explicitly dropped

The following acceptance criteria from `docs/spec-sections/004-file-preview-spec.md` are dropped under this deviation. They will not be implemented unless this deviation is reversed by a future ADR:

| Original AC | Replacement |
|---|---|
| In-app pinch-to-zoom for images | The platform image viewer handles zoom. |
| In-app multi-page PDF pager | The platform PDF viewer (Adobe / Google Drive / etc.) handles pagination. |
| In-app video playback controls (play/pause/scrub) | The platform video player handles playback. |
| In-app audio playback controls | The platform audio player handles playback. |
| In-app fallback "Open externally" button for unsupported types | All types open externally by default — there is no fallback path because there is no in-app path. |
| In-app loading spinner during preview render | The platform chooser handles its own loading; the cache-hit / decrypt-on-download path runs before the intent is launched (with our own snackbar). |
| In-app preview-specific error states (e.g., "Cannot render this PDF") | The platform handler surfaces its own errors. We surface `NO_APP` / `FAILED` outcomes via a typed snackbar. |

## Out of scope of this deviation (still tracked elsewhere)

- **iOS `view()` / `download()` real implementations** — currently FAILED stubs. The same parity-gap principle from ADR-020 applies. A future iOS-parity wave would implement these via `UIDocumentInteractionController` / `UIActivityViewController`.
- **Push notifications for conflict-detected scenarios** — different deferral; see `docs/pending/figma-impl-gaps.md` entry `conflict-push-notifications`.

## Verification

Manual: section "🧪 Manual test guide — Device A + Device B" of PR #198, Test 1 (preview-pivot current version, single-tap) and Test 2 (past-version View + Download). Both verify against expected platform behaviors.

Automated: `ExternalEditInstrumentedTest` (Android) covers `view()` + `download()` + composite-docId past-version resolution.

## Reversal criteria

This deviation would be reversed if:
1. A specific high-value file type emerges where in-app preview is meaningfully superior (e.g., for a Foldio-specific document format).
2. The Foldio app becomes the dominant "first viewer" for files it stores (i.e., users no longer have other viewers installed).
3. Zero-knowledge constraints relax (e.g., a non-ZK tier of the product launches).

None of these are anticipated in the v1 roadmap.
