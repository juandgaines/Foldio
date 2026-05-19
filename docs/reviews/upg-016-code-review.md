# Code Review: UPG-016 — Breadcrumb + MovePicker dialog fidelity pass

**Branch:** `feature/breadcrumb-move-dialog-fidelity-pass`
**Commit:** `e1a4ec3`
**Verdict:** FAIL — 2 CRITICAL · 1 WARNING · 3 NOTES

---

## Critical

**ARCH-001** — `FileBrowserScreen.kt:329-337` — Ancestor breadcrumb taps silently no-op for non-root crumbs.

`onItemClick` only handles `folderId == null` (navigates to root). Any non-null `folderId` from an ancestor crumb tap — both in the inline pill and from the expanded popover — falls through with no action. `OpenFolder(folderId: String)` already exists on `FileBrowserAction` and is the correct dispatch. This makes ancestor crumb navigation entirely broken, violating spec B5 and the existing pill behavior for crumbs other than Root.

Fix:
```kotlin
onItemClick = { folderId ->
    if (folderId == null) {
        onAction(FileBrowserAction.NavigateToRoot)
    } else {
        onAction(FileBrowserAction.OpenFolder(folderId))
    }
},
```

---

**ARCH-002** — `FoldioFolderPickerDialog.kt:274-282` — `InvalidWarningBanner` renders BELOW `CreateFolderHereRow`; spec requires the opposite order.

Design cache (`breadcrumb-move-dialog.md`, "Create folder here" section): "in Invalid state BOTH render: the warning banner appears ABOVE the 'create folder here' row." The code renders `CreateFolderHereRow` at line 274 then `InvalidWarningBanner` at line 281 — visually inverted vs the Figma ordering (drawer → banner → create-here → footer).

Fix: swap the two blocks so `InvalidWarningBanner` is emitted first when `state is FolderPickerState.Invalid`, then `CreateFolderHereRow`.

---

## Warning

**WARN-001** — `FoldioFolderPickerDialog.kt:554-556` — `PickerPrimaryButton` modifier chain: `.background(primary)` comes BEFORE `.alpha(effectiveAlpha)`.

In Compose, `Modifier.alpha(x)` creates a compositing layer that applies to everything drawn by later modifiers and child composables. With the current order:
`.clip(...).background(primary).alpha(0.38f).clickable(...)`, the background is drawn into the layout node before the alpha compositing layer is established. The background will render fully opaque when the button is disabled (alpha 0.38 applies to the child `Text` content and to subsequent draw passes, but the background draw has already committed). The visually correct chain is:

```kotlin
Modifier
    .width(width).height(PickerButtonHeight)
    .alpha(effectiveAlpha)           // layer before draw ops
    .clip(RoundedCornerShape(...))
    .background(colorScheme.primary)
    .then(if (enabled) Modifier.clickable(...) else Modifier)
```

Same issue applies to `PickerGhostButton` (line 524-526) — `alpha` is after `clip` but the ghost has transparent background so the visual impact is zero there. Only `PickerPrimaryButton` is a visible regression (disabled Move/Upload-here button appears fully opaque primary instead of 38% primary).

---

## Notes

**NOTE-001** — `InvalidWarningBanner` vertical padding at line 429: `vertical = 8.dp`. Spec G2 says 10dp. 2dp delta — visual-loop threshold should catch it in the golden diff, but worth correcting now.

**NOTE-002** — `BreadcrumbExpandedPanel` promoted to `public` (was comment-labeled `Internal`). The KDoc is explicit that this is not part of the stable public surface and production callers must use `FoldioBreadcrumb`. This matches the existing `FoldioFolderPickerCard` precedent (same split for `Dialog`/layoutlib reason). Acceptable.

**NOTE-003** — `buildCreateFolderPathHint` (line 594-605): joins crumb names with `/` via `joinToString(separator = "/")` without escaping. A folder named `foo/bar` produces `in /foo/bar` (looks like two path segments). Low real-world risk since the server likely rejects `/` in folder names, but the hint would silently mislead if it ever renders. Consider using `it.name.replace("/", "∕")` (U+2215 division slash) as a safe display substitute.

---

## Specific checked items from the brief

| Item | Result |
|---|---|
| Rule 1 (no internal `remember` in DS atoms) | PASS — `FoldioBreadcrumb` and `FoldioFolderTreeDrawer` are stateless. |
| Screen-level `remember(state.currentFolder?.id)` for `breadcrumbExpanded` | PASS — purely visual ephemeral state; keyed dismiss on navigation. Acceptable per `feedback_presentation_patterns`. |
| `BreadcrumbExpandedPanel` public promotion | NOTE-002 — acceptable, same pattern as `FoldioFolderPickerCard`. |
| Old `overflowExpanded`/`onOverflowExpandedChange` params removed | PASS — no trace in source. |
| Other callers of `FoldioBreadcrumb` using removed params | PASS — only two call sites exist (FileBrowserScreen + FolderTreeDrawer header); both compile clean. |
| `.width(PanelWidth)` removed from `FoldioFolderTreeDrawer` | PASS — width is now caller-supplied. |
| Tablet rail consumer width | PASS — `FileBrowserAdaptiveContainer.kt:286-302` passes `Modifier.fillMaxSize()` to the rail drawer within a `292.dp` outer Box; width is explicitly controlled. Dialog passes `Modifier.fillMaxWidth().height(drawerHeight)`. |
| `breadcrumbExpandable = !useTwoPane` in container | PASS — C1 satisfied. |
| FolderPickerDialog/Drawer header pass `expandable = false` (default) | PASS — `FolderTreeDrawer` calls `FoldioBreadcrumb` with no `expandable` param (defaults false). |
| `primaryEnabledOverride` preserved | PASS — plumbed through unchanged from UPG-014. |
| Layer purity | PASS — no domain/data imports in any modified file. |
| `surfaceVariant` dialog background | PASS — D1 resolved (was `surfaceContainerHighest`). |
| Fixed drawer height (349dp / 246dp) | PASS — E2 applied in `PickerBody`. |
| `CreateFolderHereRow` visibility logic | PASS — shown in Default/Invalid/Loading for both modes; suppressed in Read/Empty. |
| Loading alpha on `CreateFolderHereRow` | PASS — `enabled = state !is FolderPickerState.Loading`. |
| `path.size <= 1` early return in `FoldioBreadcrumb` | Correct behavior for Root-only path; no layout gap risk given the `Column` container. |
| Goldens coverage | PASS — `FoldioBreadcrumbInlinePreview`, `FoldioBreadcrumbExpandedPreview`, four `FoldioFolderPickerDialog` states re-recorded. All 22 golden PNGs updated. |
| Separator tint fixed to `outline` | PASS — A9 resolved (`Icons.Default.ChevronRight` now tinted `colorScheme.outline`). |
| `PickerPrimaryButton` disabled state | FAIL — WARN-001. |
| `InvalidWarningBanner` render order | FAIL — ARCH-002. |

---

## Checklist

Layer purity ✓ · DI wiring n/a (DS-only) · MVVM pattern n/a · No internal `remember` in DS atoms ✓ · Stateless DS components ✓ · Screen-level `remember` for ephemeral expand state ✓ · `breadcrumbExpandable` correctly gated on window class ✓ · Tablet rail width contract preserved ✓ · Old overflow params removed ✓ · `primaryEnabledOverride` preserved ✓ · Fixed drawer heights applied ✓ · `CreateFolderHereRow` visibility logic ✓ · **Ancestor crumb navigation broken — FAIL (ARCH-001)** · **`InvalidWarningBanner` order inverted — FAIL (ARCH-002)** · **`PickerPrimaryButton` alpha/background order — WARN-001**
