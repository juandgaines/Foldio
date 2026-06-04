# ADR-024: App-global `CopyClipboard` for cross-screen Copy/Paste flow

**Status:** Accepted.
**Date:** 2026-06-02.
**Related:** [ADR-015](./015-app-global-batch-upload-sheet-ownership.md) (sibling pattern — `BatchUploadAggregator` as app-global Koin `single` consumed by multiple VMs), [ADR-018](./018-unified-transfers-surface.md) (unified transfers feed informed which surface owns terminal feedback); GitHub issue [#194](https://github.com/PL-Coding-GmbH/Foldio/issues/194); PR [#195](https://github.com/PL-Coding-GmbH/Foldio/pull/195) (initial implementation).

## Context

PR #190 shipped a Copy action on Files (`FileContextMenu`) + Home (`FoldioItemActionsSheet`) + Recents (`FoldioItemActionsSheet`) that fired the API immediately with `parentId = null` ("same folder + server-default 'Copy of <name>' name"). Device test surfaced the UX problem: the user has no opportunity to choose the destination folder, and the same-folder copy invariably hits 409 `FILE_DUPLICATE_NAME` if they tap a second time.

Figma 1173:5025 (re-fetched during the PR #195 cycle) specifies a different flow — three frames showing a clipboard + "Paste here" pattern: (1) tap Copy on item-actions-sheet, (2) navigate; a floating "Paste here" button is visible above the bottom-nav, (3) tap Paste here → "Pasted" snackbar; clipboard cleared.

The first implementation attempt scoped clipboard state per-VM (`FileBrowserState.clipboardItem: ClipboardItem?`). The owner immediately corrected: **Copy must be triggerable from any surface (Files, Home, Recents) but Paste must only be possible from Files**, because Files is the only screen with a meaningful `currentFolder?.id` to send as the API's `parentId`. A per-VM clipboard can't model this — staging happens on Home/Recents but the consumer lives on Files.

The architectural question: where does the clipboard live?

## Decision

Promote `ClipboardItem` to an **app-global, in-memory, single-item store** behind a Koin `single`-bound interface `CopyClipboard` exposing `StateFlow<ClipboardItem?>` + `stage(item)` + `clear()`. All three feature ViewModels (`FileBrowserViewModel`, `HomeViewModel`, `RecentsViewModel`) inject `CopyClipboard`. The clipboard is the source of truth; per-VM state is a screen-facing mirror only.

```kotlin
interface CopyClipboard {
    val clipboard: StateFlow<ClipboardItem?>
    fun stage(item: ClipboardItem)
    fun clear()
}

internal class InMemoryCopyClipboard : CopyClipboard {
    private val _clipboard = MutableStateFlow<ClipboardItem?>(null)
    override val clipboard: StateFlow<ClipboardItem?> = _clipboard.asStateFlow()
    override fun stage(item: ClipboardItem) { _clipboard.value = item }
    override fun clear() { _clipboard.value = null }
}
```

Koin binding lives in `filemanagement/di/FileManagementModule.kt`:

```kotlin
single<CopyClipboard> { InMemoryCopyClipboard() }
```

**Stagers** (`HomeViewModel`, `RecentsViewModel`, `FileBrowserViewModel`) call `copyClipboard.stage(ClipboardItem(fileId, displayName, kind))` on Copy tap. They fire a per-screen `ShowClipboardStagedSnackbar(displayName)` event so the user sees feedback on the screen they initiated from. They do NOT call `fileRepository.copyFile(...)` directly.

**Consumer** (`FileBrowserViewModel`) observes `copyClipboard.clipboard` in `init {}` (NOT `.onStart{}` — see "Why init, not onStart" below) and mirrors it into `FileBrowserState.clipboardItem`. When the user taps the floating Paste here button in `FileBrowserScreen`, the VM reads `copyClipboard.clipboard.value` + `state.currentFolder?.id`, fires `fileRepository.copyFile(...)`, and on `Result.Success` calls `copyClipboard.clear()`.

## Why `init {}`, not `.onStart {}`

The standard ViewModel pattern in this codebase ([[feedback_vm_onstart_pattern]]) is to start observers in `_state.onStart {}` so they only activate when the screen subscribes — saving CPU when the user is on a different tab. **That doesn't work here**: the user can stage from Home, then navigate to Files. If FileBrowser's observer only attaches on subscribe, the FIRST time the user lands on Files after staging from Home, the clipboard mirror lags one frame and the Paste here button doesn't render until the next emission.

`init {}` activation is unconditional — `FileBrowserViewModel` starts mirroring the clipboard the moment Koin instantiates it (which happens once at app startup or once on first nav to Files, depending on Koin scope). Cost: a single `StateFlow.collect { update }` loop per VM, which is negligible.

This is a specific exception to the `.onStart {}` rule, documented inline in the VM and KDoc'd against the rule for future contributors.

## Why "Paste here" is Files-only

The Paste here button calls `fileRepository.copyFile(sourceFileId, body = CopyFileRequest(parentId = state.currentFolder?.id, ...))`. The `parentId` argument is what differentiates "where the file gets copied to" — and only `FileBrowserViewModel` has a `currentFolder` concept. Home + Recents are flat lists with no folder context.

Even if we wanted Paste on Home/Recents, the only sensible `parentId` would be "root" (null) — which is rarely what the user wants. Forcing the user to switch to Files to pick a destination is correct UX, not a limitation.

Per the owner's exact words during the PR #195 review cycle: "no easy to determine parent, just in files. I can copy from other places but just paste in the files section."

## Lifecycle

- **In-memory only.** No DataStore persistence. Clipboard dies with the process. This is acceptable because (a) Copy/Paste is a single-session gesture, not a multi-session workflow, and (b) the user can always re-stage if they accidentally killed the app.
- **Auto-clear on successful paste.** Both the file (200) and folder (202) success paths clear the clipboard. Failed paste keeps the clipboard armed so the user can navigate elsewhere and retry — DUPLICATE_NAME on paste-to-source-folder is the canonical "wrong destination, try again" case.
- **Manual cancel via the X icon on the Paste here pill** (PR #195 polish-1). Dispatches `FileBrowserAction.ClearClipboard` → `copyClipboard.clear()`.
- **No timeout.** The clipboard stays armed until success / manual clear / process death.

## Consequences

### Positive

- **Single source of truth.** No clipboard-state-divergence across VMs.
- **Same-pattern siblings.** Mirrors ADR-015's `BatchUploadAggregator` shape exactly — Koin `single`, `StateFlow` exposed, multiple VMs subscribe.
- **Future-proof.** If we ever want a clipboard indicator chip on Home/Recents (a "1 item ready to paste" badge), every VM is already subscribed; just render the chip from `copyClipboard.clipboard.collectAsState()`.
- **Testable.** `InMemoryCopyClipboard` is trivial to instantiate in tests — no test-fake needed. Production impl IS the test impl.

### Negative

- **`init {}` observer activation** bypasses the project's `.onStart {}` convention. Documented as an exception with rationale; future contributors must understand WHY for THIS singleton.
- **Memory-only persistence** means a user who copies, swipes the app away (kills the process), and reopens loses the clipboard. Accepted — Copy/Paste is a single-session gesture.
- **Adds one more app-global singleton.** Two now (`BatchUploadAggregator` + `CopyClipboard`). Each new global must justify itself architecturally (this one did); resist the temptation to add more without an ADR.

### Neutral

- Clipboard scope is feature-namespaced (`filemanagement/domain/clipboard/`) not in `core/`. Reasoning: clipboard semantics are filemanagement-specific (the entry references `FileType`). If we ever ship a non-filemanagement clipboard (e.g., a text selection clipboard for the in-app preview viewer), it can live in its own feature namespace without conflict.
- The clipboard is process-global but NOT user-global. If the user logs out (which destroys the VM scope), the clipboard's KOIN singleton lives on. The `clear()` should be called by `AuthRepository.logout()` to avoid leaking staged file references across user accounts. **Action item for follow-up**: add the cleanup hook (not in PR #195 scope; tracked as TODO in the impl).

## Migration

None. PR #195 ships this design from scratch. PR #190's immediate-fire Copy is rewritten in the same PR.

## Out of scope (deferred)

- App-global `MoveClipboard` (similar pattern for Move-cross-screen). Not needed today; Move already has its own destination-picker dialog inside FileBrowser.
- Multi-item clipboard. v1 is single-item. If multi-select Copy ever lands, extend `ClipboardItem` to `List<ClipboardItem>` and the Paste here button becomes "Paste 3 here".
- Cross-process clipboard (system Android clipboard). Out of scope; this is in-app only.
- Clipboard persistence across app launches via DataStore. Not requested; single-session use-case fits memory-only.
- Auto-clear on logout / session change. **Listed as a follow-up TODO** in the impl; should be filed as an issue when next-session work resumes.

## References

- ADR-015 (sibling — `BatchUploadAggregator` Koin singleton pattern): `docs/decisions/015-app-global-batch-upload-sheet-ownership.md`
- ADR-018 (unified transfers, informed which screen owns terminal feedback): `docs/decisions/018-unified-transfers-surface.md`
- PR #195 (initial implementation): https://github.com/PL-Coding-GmbH/Foldio/pull/195
- Issue #194: https://github.com/PL-Coding-GmbH/Foldio/issues/194
- Figma 1173:5025 (three-frame Copy/Paste flow): https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1173-5025
