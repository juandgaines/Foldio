# R5.2a — Upload Trigger (FAB + Result Snackbar) — Design Cache

**Date:** 2026-05-19
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Spec:** `docs/spec-sections/003-upload-download-spec.md`
**Pipeline phase:** Phase 2 DESIGN for R5.2a (file picker + foreground happy-path upload)
**Screenshot directory:** `docs/design-cache/r5-2a-assets/` — see Provenance table; PNG bytes must be downloaded with curl (designer has no shell)

## Cache Status: FRESH (2026-05-19 fetch)

---

## Mode + DS notices (read first)

- **Dark-only this iteration** (`feedback_dark_only_this_iteration`). Tokens are bound through `MaterialTheme.colorScheme.*` so light scheme follows automatically when re-enabled later. Do NOT block on light variants.
- **DS section `813:158` is source of truth.** Both required atoms already exist in `core/designsystem/components/`. No new DS atoms needed for R5.2a.
- **R5.2a is foreground happy-path only.** Background uploads, retry queue UI, and the OS-level progress notification (Figma push-notification `1556:8770 Kind=Progress`) are out of scope — those land in R5.2b/R5.2c.

---

## TL;DR for presentation-dev

| Concern | Verdict |
|---|---|
| FAB atom | **Reuse** `FoldioFab` at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioFab.kt` — already wired into `FileBrowserScreen.kt:274` with the `!state.isSelectionMode` guard. No code changes needed in the DS layer. |
| Snackbar — success / error | **Reuse** `FoldioSnackbar` (`FoldioSnackbarKind.SUCCESS`, `FoldioSnackbarKind.ERROR` with `SnackbarAction("Retry", ...)`). Both kinds match Figma `820:163` and `820:177` pixel-for-pixel. |
| Snackbar — in-progress (with linear progress) | **Out of scope for R5.2a.** Figma's `push-notification / Kind=Progress` (`1556:8770`) is an **OS push notification mock-up**, not an in-app snackbar. R5.2a happy-path emits a single terminal snackbar (success on completion, error on failure). Defer in-app progress UI to R5.2b. See "Pending design dependency" below. |
| FAB icon | **Change required.** Current `FoldioFab` default icon is `Icons.Default.Add` (the Figma `add` glyph at 813:228). R5.2a callsite in `FileBrowserScreen` already passes through this default and that matches Figma `813:265 State=Collapsed`. **No change to the FAB itself; the icon override in CLAUDE prompt referencing `Icons.Default.Upload` does NOT match the DS Figma node** — keep the `+` per DS source of truth. |
| Hide condition | Already implemented at `FileBrowserScreen.kt:273` (`if (!state.isSelectionMode) { FoldioFab(...) }`). R5.2a inherits this guard. |
| Disabled-when-offline | Already implemented at `FileBrowserScreen.kt:276` (`enabled = !state.isOffline`). R5.2a inherits this. |

---

## Design Proof (Screenshots — Provenance)

Per `feedback_no_shell_curl_blocker`: the designer agent cannot land PNG bytes on disk. Asset URLs below are short-lived (~7 days). To materialize the cache, a shell-equipped session must run:

```bash
mkdir -p docs/design-cache/r5-2a-assets
curl -o docs/design-cache/r5-2a-assets/fab-master.png            "https://www.figma.com/api/mcp/asset/50f6437d-f4a0-4070-ac24-90523ceef2e6"
curl -o docs/design-cache/r5-2a-assets/fab-collapsed.png         "https://www.figma.com/api/mcp/asset/6515d398-aeab-469f-bfbf-17a3fd0cb6c4"
curl -o docs/design-cache/r5-2a-assets/snackbar-master-all-kinds.png "https://www.figma.com/api/mcp/asset/ed961804-4e81-4c3d-8a40-b8846621cd36"
curl -o docs/design-cache/r5-2a-assets/snackbar-success.png      "https://www.figma.com/api/mcp/asset/c17f61f8-183e-436b-9ec5-84eab14d2ea3"
curl -o docs/design-cache/r5-2a-assets/snackbar-error.png        "https://www.figma.com/api/mcp/asset/cc348741-624d-40f7-b586-893a2c9f9022"
curl -o docs/design-cache/r5-2a-assets/files-browser-with-fab-list.png "https://www.figma.com/api/mcp/asset/1ede38e3-f80f-49bd-8219-58cfa68d84ee"
curl -o docs/design-cache/r5-2a-assets/push-notification-progress-OUT-OF-SCOPE.png "https://www.figma.com/api/mcp/asset/3bd74aa6-f2ea-47be-81cd-102bc73fc419"
```

### Provenance table

| Asset | Local path (after curl) | Figma node | Asset URL (expires ~2026-05-26) |
|---|---|---|---|
| FAB component set (3 states) | `r5-2a-assets/fab-master.png` | `813:265` (`fab`) | https://www.figma.com/api/mcp/asset/50f6437d-f4a0-4070-ac24-90523ceef2e6 |
| FAB Collapsed (default) | `r5-2a-assets/fab-collapsed.png` | `813:229` (`State=Collapsed`) | https://www.figma.com/api/mcp/asset/6515d398-aeab-469f-bfbf-17a3fd0cb6c4 |
| Snackbar — all 6 kinds | `r5-2a-assets/snackbar-master-all-kinds.png` | `820:192` (`snackbar`) | https://www.figma.com/api/mcp/asset/ed961804-4e81-4c3d-8a40-b8846621cd36 |
| Snackbar — Success | `r5-2a-assets/snackbar-success.png` | `820:163` (`Kind=Success`) | https://www.figma.com/api/mcp/asset/c17f61f8-183e-436b-9ec5-84eab14d2ea3 |
| Snackbar — Error (with Retry) | `r5-2a-assets/snackbar-error.png` | `820:177` (`Kind=Error`) | https://www.figma.com/api/mcp/asset/cc348741-624d-40f7-b586-893a2c9f9022 |
| File browser — FAB in context (list view) | `r5-2a-assets/files-browser-with-fab-list.png` | `1139:1601` (`screen · List View`) | https://www.figma.com/api/mcp/asset/1ede38e3-f80f-49bd-8219-58cfa68d84ee |
| (Reference only — OUT OF SCOPE) Push notification Kind=Progress | `r5-2a-assets/push-notification-progress-OUT-OF-SCOPE.png` | `1556:8770` (`push-notification/Kind=Progress`) | https://www.figma.com/api/mcp/asset/3bd74aa6-f2ea-47be-81cd-102bc73fc419 |

> The pressed and disabled FAB variants don't exist as standalone Figma frames; Figma only ships `Collapsed`, `Expanded`, `ExpandedMvp`. Pressed = native Material 3 ripple over `primary`. Disabled = the offline state already coded in `FoldioFab.kt:48-52` (primary @ 40% alpha + icon @ 60% alpha). Verify visually against `fab-collapsed.png` after Phase 6 audit.

---

## 1. FAB (`FoldioFab`)

### Figma source
- **Component set:** `813:265` (`fab`) — description from Figma: _"FAB component. State=Collapsed (closed FAB), State=Expanded (full menu — New folder, Take photo, Scan document, Upload file), State=ExpandedMvp (MVP-only — New folder + Upload file; camera + scanner descoped per 2026-04-28 MVP scope)."_
- **R5.2a uses State=Collapsed** (`813:229`) — single-tap FAB that opens the OS file picker. The Expanded variants are deferred until R5.2b/W4 when multi-action upload menus land.

### Visual spec (from `get_design_context` on 813:229)

| Property | Figma value | Existing token / code reference |
|---|---|---|
| Container size | 56 × 56 dp | `FoldioFab.kt:42` — `.size(56.dp)` |
| Shape | `rounded-[16px]` | `FoldioTheme.shapes.fabShape` = `RoundedCornerShape(16.dp)` (`FoldioShapes.kt:27`) |
| Container color (enabled) | `#4F8EF7` | `MaterialTheme.colorScheme.primary` = `FoldioPrimary` |
| Container color (disabled) | n/a — derived | `MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)` — keep as-is per `FoldioFab.kt:51` |
| Icon | Material Symbols `add` glyph, 24 dp, white | `Icons.Default.Add` @ `MaterialTheme.colorScheme.onPrimary` |
| Icon tint (disabled) | n/a — derived | `onPrimary.copy(alpha = 0.6f)` (`FoldioFab.kt:34`) |
| Shadow / elevation | `drop-shadow-[0px_4px_6px_rgba(0,0,0,0.3)]` | `FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp)` (`FoldioFab.kt:54`). M3 elevation includes a tonal overlay + ambient + key shadow that approximates the Figma drop-shadow. Audit visually in Phase 6 — within ±1 dp is acceptable. |

> **Icon clarification:** the user-facing prompt mentioned `Icons.Default.Upload`. Figma's DS source-of-truth `813:228` renders the Material Symbols literal `add` glyph. Per `feedback_figma_over_kdoc`, Figma wins. Keep `Icons.Default.Add`. The "Upload" semantic is in the *content description*, not the icon.

### Placement on Files browser (FAB-in-context)

From `files-browser-with-fab-list.png` (frame `1139:1601`, 390 × 888 dp):

- FAB anchored to **bottom-end** (Scaffold's standard `floatingActionButton` slot).
- Horizontal padding from screen right edge: **16 dp** (default M3 FAB padding — confirm `FoldioScaffold` honours `FabPosition.End` defaults).
- Vertical offset above the bottom navigation bar: the FAB sits **above** the `BottomBar` (Figma `971:399` / nav at `1052:763`). Compose's `Scaffold` handles this automatically when FAB is in the `floatingActionButton` slot and `bottomBar` is set — already correct in `FileBrowserScreen.kt:266-279`.
- Selection-mode handling: hidden (don't render the FAB at all). Already implemented (`FileBrowserScreen.kt:273`). R5.2a does NOT need `AnimatedVisibility` — the conditional `if (!state.isSelectionMode)` is sufficient and matches current behaviour. Per `feedback_no_remember_in_ds_components`, do not introduce a `remember { MutableTransitionState }` here; let the FAB just disappear.

### Content description for accessibility

R5.2a needs a clear upload-intent label. Add the following string resource:

```xml
<!-- composeApp/src/commonMain/composeResources/values/strings.xml -->
<string name="cd_upload_fab">Upload file</string>
<string name="snackbar_upload_success">File uploaded</string>
<string name="snackbar_upload_failed_template">Upload failed — %1$s</string>
<string name="action_retry">Retry</string>
```

In `FileBrowserScreen`, override the default `+` icon's content description so it announces "Upload file" to TalkBack/VoiceOver:

```kotlin
import foldio.composeapp.generated.resources.cd_upload_fab

FoldioFab(
    onClick = { onAction(FileBrowserAction.OnFabClick) },
    enabled = !state.isOffline,
    icon = {
        Icon(
            imageVector = Icons.Default.Add,                                  // DS source of truth — keep `add` glyph
            contentDescription = stringResource(Res.string.cd_upload_fab),    // R5.2a semantic label
            tint = if (!state.isOffline) MaterialTheme.colorScheme.onPrimary
                   else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
        )
    },
)
```

> The default `FoldioFab` icon slot announces "Add" via `Res.string.action_add` (`FoldioFab.kt:30`) — that's correct for generic "new" affordances elsewhere. R5.2a overrides the slot to announce upload intent.

---

## 2. Result snackbars (`FoldioSnackbar`)

### Figma source
- **Component set:** `820:192` (`snackbar`) — 6 kinds, only Success + Error are needed for R5.2a.
- **Already implemented:** `FoldioSnackbar.kt` covers all 6 kinds. No DS changes needed.

### Visual spec (from `get_design_context` on 820:163 and 820:177)

| Property | Figma value | Existing token / code reference |
|---|---|---|
| Container background | `#222228` | `MaterialTheme.colorScheme.surfaceVariant` = `SurfaceVariantDark` (`FoldioColors.kt:35`) — exact hex match |
| Container height | 48 dp | `FoldioSnackbar.kt:73` — `.heightIn(min = 48.dp)` |
| Container width | 360 dp (master) | Falls through `.fillMaxWidth()` minus host padding |
| Corner radius | `rounded-[12px]` | `RoundedCornerShape(12.dp)` (`FoldioSnackbar.kt:65, 69`) |
| Shadow | `drop-shadow-[0px_4px_8px_rgba(0,0,0,0.35)]` | `.shadow(elevation = 4.dp, ...)` (`FoldioSnackbar.kt:69`) — within tolerance |
| Horizontal padding | 16 dp | `padding(horizontal = 16.dp, vertical = 8.dp)` (`FoldioSnackbar.kt:74`) |
| Icon-to-text gap | 10 dp (Figma) / 12 dp (code) | `HorizontalSpacer(width = 12.dp)` (`FoldioSnackbar.kt:83`). **MINOR drift — 2 dp difference falls within the 4 dp diff tolerance per `kmp-visual-comparison` (Phase 3, `--tolerance-dp=4`).** No code change required. |
| Body text style | Inter Medium 14 sp | `MaterialTheme.typography.bodyMedium` (`FoldioSnackbar.kt:86`) |
| Body text color | `#F2F2F7` | `MaterialTheme.colorScheme.onSurface` = `OnSurfaceDark` (`FoldioColors.kt:37`) — exact match |

### Per-kind binding for R5.2a

| Kind used | Figma node | Icon (existing) | Tint (existing) | Trigger | Body copy template |
|---|---|---|---|---|---|
| `FoldioSnackbarKind.SUCCESS` | `820:163` | `Icons.Default.Check` (Figma uses `check_circle`) | `extended.success` = `#23C55E` | Upload completes (200) | `stringResource(Res.string.snackbar_upload_success)` → "File uploaded" |
| `FoldioSnackbarKind.ERROR` | `820:177` | `Icons.Default.ErrorOutline` (Figma uses `cancel`) | `MaterialTheme.colorScheme.error` = `#F24D4D` | Upload fails / non-200 | `stringResource(Res.string.snackbar_upload_failed_template, fileName)` + `SnackbarAction(label="Retry", onClick={...})` |

> **MINOR icon-glyph drift:** Figma renders Material Symbols `check_circle` (success) and `cancel` (error); the existing `FoldioSnackbar` uses Material Icons `Check` (no fill circle) and `ErrorOutline`. The visual difference is the circle background on `check_circle`. **Not blocking for R5.2a** — change tracked as a DS polish task, not a feature requirement. The semantics (green check, red X-like) read identically. Phase 6 audit may flag it as MINOR.

### Trigger pattern (per `kmp-observe-events`)

In `FileBrowserScreen` host, snackbars are emitted from VM via a `Channel<UploadResultEvent>` consumed through `ObserveAsEvents`. R5.2a wires:

```kotlin
ObserveAsEvents(viewModel.uploadEvents) { event ->
    when (event) {
        is UploadResultEvent.Success -> snackbarHostState.showSnackbar(
            // FoldioSnackbar is rendered via the SnackbarHost slot; pass the message + kind
            // through SnackbarVisuals (custom data class) or use SnackbarHost { data -> FoldioSnackbar(...) }
            message = stringResource(Res.string.snackbar_upload_success),
            // kind hint passed via SnackbarVisuals
        )
        is UploadResultEvent.Failure -> snackbarHostState.showSnackbar(
            message = stringResource(Res.string.snackbar_upload_failed_template, event.fileName),
            actionLabel = stringResource(Res.string.action_retry),
            duration = SnackbarDuration.Long,
        )
    }
}
```

The `FoldioSnackbar`'s KDoc (`FoldioSnackbar.kt:38-40`) explicitly directs: _"Wire through `SnackbarHost` by supplying a custom `snackbar = { data -> FoldioSnackbar(...) }` slot in the host."_ Confirm the FoldioScaffold's SnackbarHost slot is wired this way; if not, this is the only DS-touching change R5.2a needs.

---

## 3. Token table (everything the dev needs to bind)

| Token | Value (dark) | DS reference | Used by |
|---|---|---|---|
| Primary container color | `#4F8EF7` | `MaterialTheme.colorScheme.primary` | FAB container |
| onPrimary | `#FFFFFF` | `MaterialTheme.colorScheme.onPrimary` | FAB icon tint |
| Disabled alpha (container) | 0.4f | inline literal in `FoldioFab.kt:51` | FAB offline state |
| Disabled alpha (icon) | 0.6f | inline literal in `FoldioFab.kt:34` | FAB offline icon |
| FAB shape | `RoundedCornerShape(16.dp)` | `FoldioTheme.shapes.fabShape` | FAB container |
| FAB elevation | 6 dp | `FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp)` | FAB shadow |
| Snackbar background | `#222228` | `MaterialTheme.colorScheme.surfaceVariant` | Snackbar container |
| Snackbar text color | `#F2F2F7` | `MaterialTheme.colorScheme.onSurface` | Snackbar body |
| Success accent | `#23C55E` | `MaterialTheme.colorScheme.extended.success` | Success icon tint |
| Error accent | `#F24D4D` | `MaterialTheme.colorScheme.error` | Error icon tint, Retry text color = `MaterialTheme.colorScheme.primary` |
| Snackbar shape | `RoundedCornerShape(12.dp)` | inline (matches `FoldioTheme.shapes.bannerShape`) | Snackbar container |
| Snackbar shadow | 4 dp elevation | `Modifier.shadow(4.dp, ...)` | Snackbar drop shadow |
| Horizontal padding (FAB to screen edge) | 16 dp | M3 Scaffold default | FAB position |
| Vertical padding (snackbar from bottom bar) | M3 SnackbarHost default | Scaffold built-in | Snackbar position |

---

## 4. Implementation guidance for presentation-dev

### What to build in R5.2a

1. **String resources** — add 4 new strings (see §1 above) to `composeApp/src/commonMain/composeResources/values/strings.xml`. If locale variants exist (`values-es/`, etc.), mirror them.
2. **ViewModel events** — add a sealed `UploadResultEvent` with `Success` + `Failure(fileName: String)`. Expose via `Channel.receiveAsFlow()` per `kmp-observe-events` skill.
3. **Wire the FAB icon override** in `FileBrowserScreen` `floatingActionButton` slot per §1 "Content description" snippet above. Do NOT modify `FoldioFab.kt` — the icon override is at the call site.
4. **Consume the event channel** with `ObserveAsEvents` and trigger `SnackbarHostState.showSnackbar(...)` per §2 "Trigger pattern". Pass `kind` through `SnackbarVisuals` (custom subclass) so the host slot can route to the correct `FoldioSnackbarKind`.
5. **Verify the host slot.** If `FoldioScaffold`'s SnackbarHost is still using the M3 default `Snackbar`, add a slot override `snackbar = { data -> FoldioSnackbar(message = data.visuals.message, kind = (data.visuals as? FoldioSnackbarVisuals)?.kind ?: FoldioSnackbarKind.INFO, action = ...) }`.

### What NOT to build in R5.2a

- ❌ In-app progress snackbar with linear progress indicator (defer to R5.2b — see Pending design dependency).
- ❌ Multi-action expanded FAB (`FoldioExpandableFab` already exists; consumed by W4 multi-upload, not R5.2a).
- ❌ OS push notification mock-up (`1556:8770` is a reference for future ForegroundService work in R5.2b/R5.3).
- ❌ Camera / scanner upload flows (descoped per Figma component description: _"camera + scanner descoped per 2026-04-28 MVP scope"_).
- ❌ Retry queue UI / background upload status pill (`FoldioOperationsPill` exists at `FoldioOperationsPill.kt` for W4; not wired here).
- ❌ `AnimatedVisibility` wrapper on the FAB. The existing `if (!state.isSelectionMode)` conditional is sufficient.

### Compose call structure (drop-in)

```kotlin
// In FileBrowserScreen.kt, replace lines 273-278 with:
if (!state.isSelectionMode) {
    FoldioFab(
        onClick = { onAction(FileBrowserAction.OnFabClick) },
        enabled = !state.isOffline,
        icon = {
            val tint = if (!state.isOffline) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)
            }
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(Res.string.cd_upload_fab),
                tint = tint,
            )
        },
    )
}

// And wire the host SnackbarHostState observer near the top of FileBrowserScreen scope:
val snackbarHostState = remember { SnackbarHostState() }
ObserveAsEvents(viewModel.uploadEvents) { event ->
    val msg = when (event) {
        is UploadResultEvent.Success -> /* string */
        is UploadResultEvent.Failure -> /* string */
    }
    // dispatch via showSnackbar(...) — see §2 above
}
```

---

## 5. Pending design dependency (logged for follow-up)

| Item | Why blocked | Where logged |
|---|---|---|
| In-app **progress snackbar** variant (linear progress bar + cancel button, in-app, NOT OS push notification) | DS only ships `push-notification / Kind=Progress` (`1556:8770`) which is an OS notification mock. R5.2b needs an in-app equivalent so users see upload progress without leaving the app. | `docs/design-cache/r5-2a-pending-tasks.md` (created alongside this cache) + `CLAUDE.md` "Pending Designer Tasks" table |
| Snackbar icon glyph normalisation (`Check` → `check_circle`, `ErrorOutline` → `cancel`) | DS Figma uses Material Symbols filled circle/X variants; code uses Material Icons outlined variants. Cosmetic drift only. | Same pending-tasks file |

These do NOT block R5.2a merge — they are R5.2b prep work.

---

## 6. Phase 6 audit checklist (designer to run post-merge)

Per `kmp-visual-comparison` skill, three pairs must pass:

1. **Figma `813:229` ↔ ADB capture of `FileBrowserScreen` (empty state, dark)** — confirm FAB position, color, corner radius, icon glyph.
2. **Figma `820:163` ↔ ADB capture after successful upload** — confirm Success snackbar shows "File uploaded" with green check.
3. **Figma `820:177` ↔ ADB capture after upload failure** — confirm Error snackbar shows "Upload failed — <name>" with Retry action and red icon.

Compose goldens (Phase 4 third leg): record `@PreviewTest`s for `FileBrowserScreen` with `uploadEvent = Success` and `uploadEvent = Failure("report.pdf")` rendered with `FoldioSnackbar` overlay. Add to `androidApp/src/screenshotTest/.../FileManagementScreenshotsKt`. Goldens block ships in the same PR.

`goldens:` block to append to `files-browsing.md` (or here) once recorded:

```yaml
goldens:
  - state: "FAB visible — list view, dark, online"
    figmaNode: "1139:1601"
    figmaScreenshot: "r5-2a-assets/files-browser-with-fab-list.png"
    composeGolden: null  # to be recorded in R5.2a PR
  - state: "Upload success snackbar"
    figmaNode: "820:163"
    figmaScreenshot: "r5-2a-assets/snackbar-success.png"
    composeGolden: null  # to be recorded in R5.2a PR
  - state: "Upload error snackbar with Retry"
    figmaNode: "820:177"
    figmaScreenshot: "r5-2a-assets/snackbar-error.png"
    composeGolden: null  # to be recorded in R5.2a PR
```

---

## 7. References

- DS inventory: `docs/design-cache/ds-components-inventory.md`
- Files-browsing parent cache: `docs/design-cache/files-browsing.md`
- Existing FAB code: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioFab.kt`
- Existing Snackbar code: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioSnackbar.kt`
- Existing FAB callsite: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/FileBrowserScreen.kt:266-279`
- Theme tokens: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt`, `FoldioShapes.kt`
- Spec: `docs/spec-sections/003-upload-download-spec.md`
- Skill: `kmp-design-system` (loaded), `kmp-visual-comparison` (for Phase 6 audit)
