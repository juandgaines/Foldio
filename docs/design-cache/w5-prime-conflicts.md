# W5' — Conflict Resolution dialogs (D1 EditEdit + D2 DeletedElsewhere)

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> **Last fetched:** 2026-06-02 via Figma MCP (`get_metadata`, `get_design_context`, `get_screenshot`).
> Companion caches: `docs/design-cache/w5a-4-conflicts-tablet.md` (the read-only row + chip already shipped), `docs/design-cache/sync.md`, `docs/design-cache/sync-rows-spec.md`.
> Sister doc: `docs/pending/figma-impl-gaps.md` (push-notifications row deferred — see §7).
>
> **Dark mode only.** Reuse `ColorScheme.extended.*` tokens.
> **DS source of truth.** When this cache and a DS component disagree, the DS node wins.
> This cache is what presentation-dev reads — zero Figma MCP calls on the dev side.

---

## Figma fetch provenance (READ THIS FIRST)

The Figma MCP server **is configured** this session and was queried live.

| Node | Tool | Output |
|---|---|---|
| `1475:8487` | `get_metadata` | D1 (`1460:8485` → instance `1537:8727`) 380×287; D2 (`1460:8525` → instance `1537:8754`) 380×303; D4 name-collision (out of W5' scope). |
| `1537:8727` (D1) | `get_design_context` | Full React+Tailwind reference for the EditEdit dialog — exact tokens captured below. |
| `1537:8754` (D2) | `get_design_context` | Full React+Tailwind reference for the DeletedElsewhere dialog. |
| `1578:8774` | `get_metadata` | Edge-cases page: Row 1 (confirm dialogs), Row 2 (sync/auth phones), Row 3 (snackbar showcase), Row 4 (push notifications — **out of scope, deferred**), Row 5 (inline-card showcase Warning/Info/Error). |
| `1582:9215` (Row 3 snackbar showcase) | `get_design_context` | 5 snackbar instances captured — copy + kinds noted below. |
| `1582:9357` (Row 5 inline-card) | `get_design_context` | Warning (`#F5A623` @ 0.08 bg, 0.25 border), Info (`#4F8EF7`), Error (`#F24D4D`). |
| `1444:8111` (Sync section) | not refetched this pass | Confirmed in W5a-4 cache (2026-05-26). Conflict row already ships in `SyncScreen.kt:1301-1311` (`FoldioInlineCard` Warning kind bound to `conflictsCount > 0`). No drift detected from the existing cache. |

**Variable defs:** `get_variable_defs` on `1475:8487` returned `{}` — these dialogs use **raw hex literals**, not bound variables. The cache below resolves each literal to its semantic token in `core/designsystem/theme/`. Where a literal does not match a token cleanly, that's flagged.

**Confidence: HIGH** for both dialogs and all DS-gap callouts (every measurement + token verified against the React+Tailwind output of `get_design_context`). MEDIUM for §5 (inline-card on Sync header — already in code; no fetch contradiction).

---

## §1 — D1 EditEdit dialog

> **Figma node:** `1537:8727` (instance of `1536:8709` dialog · ResolveEditEdit / Horizontal). Frame `1460:8485` is `380×287`; dialog instance itself is **340×256**.
> Screenshot URL (short-lived, fetched 2026-06-02): https://www.figma.com/api/mcp/asset/0bce13c8-4393-472b-b37d-79b95c9d0eb1 (full strip — D1 is the left tile)

### Container

| Element | Value | Token mapping |
|---|---|---|
| Width | **340.dp** | matches `core/designsystem/theme/FoldioShapes.kt` dialog max-width |
| Auto-height (Hug) — captured at 256 | content-driven | — |
| Background fill | `#1E1E24` | `MaterialTheme.colorScheme.surfaceVariant` (already what `FoldioDialog` uses) |
| Border | 1dp `rgba(255,255,255,0.06)` | `MaterialTheme.colorScheme.outline.copy(alpha = 0.06f)` (matches `FoldioVersionCell.kt:99`) |
| Corner radius | **16.dp** | matches `FoldioTheme.shapes.dialogShape` |
| Internal padding | **20.dp** all sides | **DEVIATION from `FoldioDialog`** — current `FoldioDialog` uses 24.dp. See §8 gap inventory. |
| Vertical rhythm | 16.dp gap between rows (title-row, body, version-cells, buttons) | — |

### Title row (`1536:8710` "title-row")

`Row` filling width, space-between, vertically centred.

| Element | Value | Token |
|---|---|---|
| Title | "**Resolve conflict**" | `Res.string.conflict_dialog_d1_title` (NEW string resource) |
| Title type | Inter Semi Bold **16sp** | `MaterialTheme.typography.titleMedium` (verify: titleMedium = 16sp in `FoldioTheme.typography.kt`) |
| Title color | `#F2F2F7` | `colorScheme.onSurface` |
| Close glyph | "×" Inter Medium **18sp** | `Icons.Filled.Close` — note Figma uses a literal `×` character, not Material `close` glyph. **Use `Icons.Filled.Close` for a11y** — visually identical at 18.dp. |
| Close color | `#8E8E9A` | `colorScheme.onSurfaceVariant` |
| Close tap target | wraps the glyph — recommend a `40.dp` square interactive target for a11y | a11y label `Res.string.conflict_dialog_close_a11y` (NEW) |

### Subtitle (`1536:8713`)

Single line filling width, no top spacer beyond container 16.dp gap.

| Element | Value | Token |
|---|---|---|
| Copy | "**{filename} · Modified on {N} devices**" — Figma shows literal `banner_final.png · Modified on 2 devices` | `Res.string.conflict_dialog_d1_subtitle` (NEW) with `%1$s` filename + `%2$d` device count |
| Type | Inter Regular **13sp** | `MaterialTheme.typography.bodySmall` (verify 13sp) |
| Color | `#8E8E9A` | `colorScheme.onSurfaceVariant` |

> **Substitution slot:** `{filename}` = `ConflictRecord.displayName`. `{N}` = always 2 in v1 (a conflict is by definition between the local pending and the server head). Plural-aware string: use `pluralStringResource` so "1 device" never appears.

### Version-cells row (`1536:8714` "version-cells")

`Row` filling width, **8.dp gap**, two cells each `flex-[1_0_0]` (equal width split).

- Each cell is a `FoldioVersionCell` instance — see §3 spec for the atom.
- **Left cell** = `YOUR VERSION` (Default unselected state) — represents `mineVersionId`. Mocked device: `Pixel 7 Pro`, `Mar 15, 2:34 PM`, `2.1 MB`, glyph `smartphone`.
- **Right cell** = `SERVER VERSION` (Selected state — primary border `#4F8EF7`, tinted bg `rgba(79,142,247,0.06)`) — represents `theirsVersionId`. Mocked device: `MacBook Pro`, `Mar 15, 3:12 PM`, `2.3 MB`, glyph `laptop_mac`.

> **DESIGN INTENT — the "Selected" state previews "Use Server" being the primary action.** The right cell is pre-selected in Figma because "Use Server" is the primary button. We render BOTH cells in their `isSelected = false` state in the dialog (no pre-pick) — the user explicitly chooses by tapping a CTA. Cells are tappable in the existing atom but the ViewModel may ignore the click (CTAs are the resolution surface, not the cells). **Recommendation:** route cell-click through the same action as the matching CTA (`onYourVersionClick → onKeepMine`, `onServerVersionClick → onKeepTheirs`) so the cells are not dead-clickable affordances. Phase 6 will audit.

### Button row (`1536:8729` "buttons")

`Row` filling width, **8.dp gap**, three buttons each `flex-[1_0_0]` (equal split). Order **LEFT → RIGHT**:

| Position | Label | Variant | Bg | Border | Text | Token | DS atom |
|---|---|---|---|---|---|---|---|
| 1 | **Keep Mine** | Secondary outline | transparent | 1dp `rgba(255,255,255,0.14)` | `#F2F2F7` Inter Semi Bold 13sp | `colorScheme.onSurface` + outline | `FoldioSecondaryButton` |
| 2 | **Keep Both** | Secondary outline | transparent | 1dp `rgba(255,255,255,0.14)` | `#F2F2F7` Inter Semi Bold 13sp | same | `FoldioSecondaryButton` |
| 3 | **Use Server** | **Primary** | `#4F8EF7` | none | `#0A0A0E` Inter Semi Bold 13sp | `colorScheme.primary` / `colorScheme.onPrimary` | `FoldioPrimaryButton` |

- Button height = `py-[10] + 13sp text + line-height` ≈ **36-40.dp** intrinsic. Use `FoldioButtonSize.XS` (22.dp min-height) — current XS may be too short; verify with goldens. **PROBABLE DEVIATION** — Figma is ~38.dp; current XS=22.dp, Default=48.dp. Recommend adding `FoldioButtonSize.S` = **36.dp** OR accept Default=48.dp for these CTAs (slight Figma drift). Flag for Phase 6 — presentation-dev to decide; Default=48.dp is the safer call and reads fine in dark-mode preview.
- Button radius = **10.dp** internal `px-[12] py-[10]`. `FoldioPrimaryButton` doesn't expose corner radius — uses theme default (likely 12.dp). Minor token drift; not blocking.
- Label typography: Inter Semi Bold **13sp** — `FoldioButtons.kt` text uses 15sp by default for Default size. With `XS` size it currently keeps 15sp too. **DEVIATION** — dialog buttons want 13sp; the buttons library may need a `compact` text-size param. Phase 6 will audit visually; if golden passes at 15sp, accept; else add a 13sp variant.

### Loading state (during a resolve API call)

- All three buttons set `enabled = false` (or `isLoading = true` on the active one — Primary already shows `CircularProgressIndicator`).
- Scrim tap → no dismiss while loading (`dismissOnBackPress = false`, `dismissOnClickOutside = false` on the dialog properties).
- Title × also disabled during the call.

---

## §2 — D2 DeletedElsewhere dialog

> **Figma node:** `1537:8754` (instance of `1536:8736` dialog · ResolveDeletedElsewhere / Horizontal). Frame `1460:8525` is `380×303`; dialog instance is **340×272**.
> Screenshot: included in the same strip — D2 is the centre tile.

### Container

Same as D1 (`340.dp` wide, surfaceVariant bg, 1dp outline-06 border, 16.dp radius, 20.dp internal padding, 16.dp vertical gap). **No icon plate.** No top-aligned warning glyph.

### Title row

| Element | Value | Token |
|---|---|---|
| Title | "**File deleted elsewhere**" | `Res.string.conflict_dialog_d2_title` (NEW) |
| Type | Inter Semi Bold 16sp | `titleMedium` / `onSurface` |
| Close × | identical to D1 (`Icons.Filled.Close`, `onSurfaceVariant`, 18.dp glyph in 40.dp tap target) | — |

### Subtitle (`1536:8740`)

| Element | Value | Token |
|---|---|---|
| Copy | "**{filename} was deleted from another device. Your local edits aren't saved.**" — Figma shows `banner_final.png was deleted from another device. Your local edits aren't saved.` | `Res.string.conflict_dialog_d2_subtitle` (NEW) with `%1$s` filename |
| Type | Inter Regular 13sp | `bodySmall` / `onSurfaceVariant` |

> **Word-break note:** the Figma uses `[word-break:break-word]` on this subtitle — long filenames must wrap. Implementation: pass `softWrap = true` (default) and let the Text breathe across 2-3 lines.

### Version-cells (`1536:8741`)

`Row` filling width, **no gap**, single cell `flex-[1_0_0]` (fills width).

- **One cell, "YOUR LOCAL VERSION" role** — note the Figma role label is "YOUR LOCAL VERSION", **not "YOUR VERSION"** as on D1.
- State: **Selected** (primary border `#4F8EF7`, tinted bg `rgba(79,142,247,0.06)`) — the only choice in D2 is which side of the dialog (Discard vs Save as new), and the cell is fixed.
- Mocked content: `smartphone` glyph, `iPhone 15`, `Mar 15, 4:18 PM`, `2.3 MB`.

> **Role label drift between D1 and D2:** D1 cells say "YOUR VERSION" / "SERVER VERSION"; D2 says "YOUR LOCAL VERSION". The atom enum `VersionCellKind` (YOURS / THEIRS) is binary today — add a third role string or extend the existing `YOURS` to accept an optional `roleLabel` override. **Recommendation:** add `VersionCellKind.YOURS_LOCAL` so D2 reads "YOUR LOCAL VERSION" without overload. Flagged in §8.

### Button row (`1536:8749` "buttons")

`Row` filling width, **8.dp gap**, two buttons each `flex-[1_0_0]`. Order LEFT → RIGHT:

| Position | Label | Variant | DS atom |
|---|---|---|---|
| 1 | **Discard** | Secondary outline (transparent bg, 1dp `rgba(255,255,255,0.14)` border, `onSurface` text) | `FoldioSecondaryButton` |
| 2 | **Save as new** | **Primary** (`#4F8EF7` bg, `onPrimary` text) | `FoldioPrimaryButton` |

> **Destructive treatment:** Figma renders Discard as a neutral secondary — NOT a red destructive. The body subtitle already conveys destructiveness ("Your local edits aren't saved"). Do NOT pull `FoldioDestructiveButton` for Discard. Confirm dialog (a follow-up confirmation before discarding) is OUT of scope per the plan — Discard executes immediately.

---

## §3 — `FoldioVersionCell` DS atom (UPDATE — atom already exists; needs re-skin)

> **Status:** EXISTS at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioVersionCell.kt` (re-skinned 2026-05-28 for W5' parity). **Re-skin required** because the current atom is fixed-size `140×94.dp` (matches the standalone Figma `1535:8723` showcase), but the W5' dialogs need fluid-width cells (`flex-[1_0_0]`).

### Required atom changes

| Change | Current | Target |
|---|---|---|
| Width | hard-coded 140.dp | accept fluid via `modifier` — caller passes `Modifier.weight(1f)` from the dialog Row |
| Height | hard-coded 94.dp | `wrap-content` (Figma is content-driven; cell stacks to ~94.dp at this content shape but should not constrain) |
| `size()` | `.size(width = 140.dp, height = 94.dp)` | remove → `.fillMaxWidth()` only when modifier delegates it |
| Role label enum | `YOURS` / `THEIRS` | add `YOURS_LOCAL` for D2's "YOUR LOCAL VERSION" copy (or accept a `roleLabel: String? = null` override) |
| Click behaviour | always `clickable(onClick)` | accept nullable `onClick: (() -> Unit)? = null` — D2 cells are non-interactive |

### Layout (unchanged structure)

```
Column (12.dp padding, 4.dp vertical spacing per Figma — current atom has 2.dp, slight drift)
  ├─ Role label (JetBrains Mono 10sp Regular, 0.6px letter-spacing, color #5C5C66 = onSurfaceVariant @ deeper tone)
  ├─ Device row (Row, 6.dp gap, Center vAlign)
  │    ├─ Device glyph (14.dp Material Icons Regular — Figma uses literal `smartphone` / `laptop_mac` glyphs; map via VersionDeviceKind)
  │    └─ Device name (Inter Medium 12sp, color #F2F2F7 = onSurface, single-line ellipsis)
  ├─ Timestamp (JetBrains Mono 11sp Regular, color #8E8E9A = onSurfaceVariant)
  └─ Size (JetBrains Mono 11sp Regular, color #8E8E9A = onSurfaceVariant)
```

> **Token drift to flag for Phase 6:**
> 1. Role label color `#5C5C66` is **darker** than `colorScheme.onSurfaceVariant` (`#8E8E9A`). Atom currently uses `onSurfaceVariant` → it'll read brighter than Figma. Either accept (close enough) or add a `surfaceVariantDim` extended token. Recommend accepting — sub-1% pixel delta in audit.
> 2. **JetBrains Mono** is the Figma family for role label / timestamp / size, NOT Inter. Current atom uses default theme typography (likely Inter). **The theme does not register JetBrains Mono** — see flag below. The audit will read text-content-correct but font-family-drifted. Accept for v1 (matches the existing FileVersionRow precedent of "no JetBrains Mono in theme" — see [[project_file_versioning_design]]); add as a follow-up.

### States

| State | Background | Border | Border width |
|---|---|---|---|
| Default | `colorScheme.surface` (Figma `#0A0A0E`) | `colorScheme.outline.copy(alpha = 0.06f)` | 1.dp |
| Selected | `colorScheme.primary.copy(alpha = 0.06f)` (Figma `rgba(79,142,247,0.06)`) | `colorScheme.primary` (Figma `#4F8EF7`) | **1.dp** in Figma, atom currently uses 1.5.dp — DEVIATION; align to 1.dp |

### Corner radius

12.dp — matches atom.

### `VersionCellKind` proposal

```kotlin
enum class VersionCellKind {
    YOURS,        // D1 left — "YOUR VERSION"
    THEIRS,       // D1 right — "SERVER VERSION"
    YOURS_LOCAL,  // D2 single — "YOUR LOCAL VERSION"
}
```

New string resources: `ds_version_cell_yours_local` ("YOUR LOCAL VERSION").

---

## §4 — Conflict-row badge color (W5a-4 confirmation)

The W5a-4 cache established the conflict row badge is **amber `extended.warning` (`#F5A623`)**, NOT red. This W5' fetch **confirms zero drift**:

- The Figma `inline-card / Warning` variant (`1582:9358` instance of `813:274`) uses `#F5A623` for icon, border `rgba(245,166,35,0.25)`, bg `rgba(245,166,35,0.08)`. Exact token match to `extended.warning`.
- The Sync-section screenshot in W5a-4 (`phone-D-failures-needs-action.png`) still shows the amber Resolve pill + amber circular badge.
- The shipped `SyncScreen.kt:1359` already binds `state.conflictsCount > 0` → `extended.warning` for the chip attention dot.

**No token migration required.** Presentation-dev: continue using `extended.warning` for the conflict row, the resolve pill outline, the inline-card on the Sync header, and the chip dot. Red (`colorScheme.error` / `#F24D4D`) remains exclusively for **Failed** rows — that contrast is load-bearing.

---

## §5 — Inline-card banner on the Sync screen header (already shipped)

**Status:** ALREADY WIRED in code at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt:1301-1311`. Renders `FoldioInlineCard(kind = InlineCardKind.WARNING, ...)` when `state.conflictsCount > 0`.

W5' adds no new banner. The Figma `1578:8774` Row 5 (`1582:9358`) showcases the Warning inline-card token (`#F5A623` icon + text); the Sync screen already binds it.

**Copy:** the existing `Res.string.sync_conflicts_banner` is "N conflicts need your attention" (or equivalent — verify against codebase strings). If Figma copy differs, flag in Phase 6; otherwise leave as-is.

---

## §6 — Snackbars (resolution feedback)

The post-resolution snackbar uses the existing `FoldioSnackbar` DS atom. **No new snackbar kinds required** — `SUCCESS` and `ERROR` cover the W5' resolutions.

### Recommended copy strings (all NEW string resources)

| Trigger | Kind | Copy | String resource |
|---|---|---|---|
| Keep Mine success | SUCCESS | "Conflict resolved — keeping your version" | `conflict_resolved_keep_mine_snackbar` |
| Use Server success | SUCCESS | "Conflict resolved — server version kept" | `conflict_resolved_keep_theirs_snackbar` |
| Keep Both enqueued | SUCCESS | "Saving both versions" | `conflict_resolved_keep_both_snackbar` |
| Discard success (D2) | SUCCESS | "Local changes discarded" | `conflict_d2_discard_snackbar` |
| Save as new success (D2) | SUCCESS | "Saved as new file" | `conflict_d2_save_as_new_snackbar` |
| Stale base (409 on keep-mine / keep-theirs) | ERROR | "Sync state changed — try resolving again" | `conflict_stale_retry_snackbar` |
| `KEEP_BOTH_TOKEN_INVALID` (400) | ERROR | "This conflict was already resolved on another device" | `conflict_keep_both_token_invalid_snackbar` |
| Network failure during call | ERROR | typed-error from `coreErrorToUiText` (already mapped) | reused |
| Foreground conflict-detected SSE | WARNING | "Conflict detected on {filename}" + "Resolve" action | `conflict_detected_foreground_snackbar` (action button label `conflict_resolve_action`) |

> **Snackbar icon-family note ([[project_designer_task_extended_colors]] follow-up):** the Figma snackbar showcase (`1582:9215`) uses `Material_Symbols_Outlined` glyphs (`check_circle`, `content_copy`, `wifi`). The `FoldioSnackbar` atom uses `Icons.Filled.CheckCircle` / `Icons.Filled.Refresh` (closer to filled rounded). Drift is **DS-wide, pre-existing, not W5' scope** — already tracked in `docs/design-cache/r5-2a-pending-tasks.md`. Do not block W5' on this.

> **Note — no new `Kind=Progress` snackbar:** W5' Keep Both does NOT show a progress snackbar inside the dialog (per AC-W5p-B-029, dismiss after enqueue and let the Sync screen's Transferring section show the re-upload). The R5.2b pending task for a `Kind=Progress` snackbar variant remains relevant for the in-app upload feed, NOT for W5'.

---

## §7 — Push-notifications row (OUT OF SCOPE — deferred)

> **Figma node:** `1582:9296` Row 4 — "System push notifications · 4 cards · push-notification 1556:8825".
> Instances: `1582:9300`, `1582:9316`, `1582:9327`, `1582:9341` (4 mocked notification cards).

**Decision (2026-06-02):** per user direction in `/Users/juandroiddev/.claude/plans/preview-its-delaegated-to-humble-peach.md` §"Out of scope / follow-ups", FCM/APNs scaffolding is **not in v1**. The in-app `FoldioSnackbar(kind = WARNING, action = "Resolve")` covers conflict surfacing for foregrounded sessions (see §6 last row, AC-W5p-B-048).

The Figma frames remain documented in `docs/pending/figma-impl-gaps.md` under a new entry `conflict-push-notifications` (filed alongside this cache — see §9). No implementation action this PR.

---

## §8 — DS gaps inventory

Against `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/`:

| DS atom | Status | Notes |
|---|---|---|
| `FoldioDialog` | **EXISTS** with caveat | API already has `RESOLVE_EDIT_EDIT` + `RESOLVE_DELETED_ELSEWHERE` kind stubs (see `FoldioDialog.kt:46-48`). **But:** the current dialog enforces an icon-plate + centred title + fixed 141.dp two-button row. W5' dialogs have **no icon plate**, **left-aligned title row with × close**, and **3-button row** (D1) / 2-button row (D2) with `flex-1` distribution. **Recommendation:** presentation-dev builds `ConflictResolutionDialog` directly on `BasicAlertDialog` + `Surface` (the `FoldioDialog` template doesn't fit) — see plan §Part B §4. Or, extend `FoldioDialog` with a `showIconPlate: Boolean = true` + `titleAlignment` + slot-based actions. The first path is lower risk this iteration. |
| `FoldioButton` (Primary / Secondary) | **EXISTS** | Use `FoldioPrimaryButton` for primary CTA, `FoldioSecondaryButton` for outlined CTAs. Button height drift flagged in §1 — accept Default 48.dp or add an `S` size (36.dp). Presentation-dev's call. |
| `FoldioInlineCard` | **EXISTS** | Already wired on Sync screen for the conflictsCount > 0 banner. No change. |
| `FoldioSnackbar` | **EXISTS** | `SUCCESS` + `ERROR` + `INFO` + `WARNING` (via `FoldioSnackbarKind` — verify `WARNING` exists; if not, use `INFO` for foreground conflict-detected and accept icon-color drift). Code shows `SUCCESS / RECONNECT / ERROR / INFO / MOVE / BULK_PARTIAL` — **no explicit WARNING kind.** Phase 6: presentation-dev to choose between adding `WARNING` to `FoldioSnackbarKind` (preferred, matches Figma `1556:8825` push-notification amber accents and §6's foreground snackbar) OR reusing `INFO` for the foreground conflict-detected event. Adding `WARNING` is the cleaner call and a single-line atom change. **Flagged as a NEW sub-enum value.** |
| `FoldioVersionCell` | **EXISTS — RE-SKIN REQUIRED** | Currently fixed 140×94.dp; W5' needs fluid width + `YOURS_LOCAL` enum + 1.dp selected border (currently 1.5.dp) + optional nullable `onClick`. See §3. |
| `FoldioPrimaryButton.size = S (36.dp)` | **NEW OR ACCEPT-DRIFT** | Dialog buttons are ~38.dp tall. Either add `FoldioButtonSize.S = 36.dp` OR accept the Default 48.dp visual drift. Presentation-dev's call. |
| `FoldioSnackbarKind.WARNING` | **NEW (single-line)** | Add to enum + tint/icon mapping inside `FoldioSnackbar.kt`. Amber icon + amber text on `surfaceVariant` bg. |
| `ds_version_cell_yours_local` string | **NEW** | "YOUR LOCAL VERSION" for the D2 cell role label. |
| All other strings (10 in §6 + 4 in §1/§2 titles/subtitles) | **NEW** | See §1, §2, §6 tables. |
| Push-notification component (`1556:8825`) wrapper | **NOT NEEDED (deferred)** | Per §7. |

### NEW atoms summary (count: 0 new full atoms; 2 enum/string additions; 2 sub-spec extensions)

- **0** brand-new DS components.
- **1** sub-enum addition: `FoldioSnackbarKind.WARNING`.
- **1** enum addition + atom reskin: `FoldioVersionCell` (`YOURS_LOCAL` + fluid-width + nullable click).
- **1** optional new button size: `FoldioButtonSize.S = 36.dp` (only if presentation-dev decides drift is unacceptable).
- **~15** new string resources.

> Phase 6 will verify the lack-of-icon-plate dialog rendering and the 3-button row layout match Figma `1537:8727` and `1537:8754` exactly via `kmp-visual-comparison` three-way (Figma ↔ Golden ↔ App).

---

## §9 — Code-side observations from the fetch (flagged, do NOT touch)

Per the constraint "if you notice a code-side bug in the existing W5a-4 conflict row while fetching, flag it in the cache doc but do not edit code":

1. **`FoldioDialog.kt:46-48` stub kinds work for type-routing but do NOT enable W5' dialog rendering.** The stub kinds resolve to the WARNING icon-plate + primary confirm button — that is NOT what the Figma W5' dialogs render. Presentation-dev cannot just pass `kind = RESOLVE_EDIT_EDIT` to `FoldioDialog` and expect the right output; they must build the conflict dialog as a sibling composable that wraps `BasicAlertDialog` + `Surface` directly. The stub kinds can be **deleted** during W5' implementation since they don't carry useful rendering logic — or left for backward source-compat. (No PR break either way.)
2. **`FoldioVersionCell.kt:114` `.size(width = 140.dp, height = 94.dp)`** — hard-coded; will break the `flex-1` dialog row. Presentation-dev MUST re-skin per §3 before wiring D1/D2.
3. **`SyncState.kt` `conflicts: List<SyncConflictRow>`** already exists per W5a-4 cache. Verify it carries enough fields for the dialog (`mineVersionId`, `theirsVersionId` nullable, `mineDeviceName`, `theirsDeviceName`, `mineSizeBytes`, `theirsSizeBytes`, `mineTimestamp`, `theirsTimestamp`, `mineDeviceKind`, `theirsDeviceKind`). If shared-dev's W5' schema migration adds these via the `Detection` discriminator (per AC-W5p-B-007), great; else flag.

---

## §10 — Cross-spec links

| Area | Spec | AC IDs |
|---|---|---|
| Conflict resolution dialogs | `007-conflict-resolution-spec.md` §7.1-§7.3 | AC-W5p-B-005..046 |
| Spec-007 §7.5 implementation notes | append per plan §Part B §7 | — |
| Reliability (Keep Both re-upload survives kill) | `014-reliability-spec.md` §14.3 | REL-002 |
| Security (no plaintext on disk) | `015-security-spec.md` §15.2 | SEC-001..003 |
| Backend API | `docs/backend-api/10-conflict-resolution.md` | three resolve endpoints |
| W5a-4 read-only row | `docs/design-cache/w5a-4-conflicts-tablet.md` | AC-W5a-4-001..009 (already shipped) |

---

## §11 — `goldens:` block (for Phase 6 audit per `kmp-visual-comparison`)

```yaml
goldens:
  - state: "D1 EditEdit dialog (dark)"
    figmaNode: "1537:8727"
    figmaScreenshot: "w5-prime-conflicts-screenshots/01-d1-edit-edit.png"
    composeGolden: null  # not yet recorded — Phase 3 presentation-dev to add @PreviewTest
  - state: "D2 DeletedElsewhere dialog (dark)"
    figmaNode: "1537:8754"
    figmaScreenshot: "w5-prime-conflicts-screenshots/02-d2-deleted-elsewhere.png"
    composeGolden: null
  - state: "FoldioVersionCell — YOURS Default (re-skin)"
    figmaNode: "1535:8709"
    figmaScreenshot: "w5-prime-conflicts-screenshots/03-cell-yours-default.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionCellYoursDarkPreview_*.png"
    liveAdb: "deferred — re-skin not yet consumed by a screen"
  - state: "FoldioVersionCell — THEIRS Selected"
    figmaNode: "1535:8716"
    figmaScreenshot: "w5-prime-conflicts-screenshots/04-cell-theirs-selected.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionCellTheirsSelectedDarkPreview_*.png"
    liveAdb: "deferred — re-skin not yet consumed by a screen"
  - state: "FoldioVersionCell — YOURS_LOCAL (D2)"
    figmaNode: "1536:8742"  # the D2-internal cell instance
    figmaScreenshot: "w5-prime-conflicts-screenshots/05-cell-yours-local.png"
    composeGolden: null  # NEW enum value — preview to be added
```

**Note:** screenshots in `w5-prime-conflicts-screenshots/` are pending — designer cannot land PNG bytes on disk per [[feedback_no_shell_curl_blocker]]. The Figma image URLs are short-lived (24-48h). Sister docs need a shell follow-up. Provenance URLs (fetched 2026-06-02):

- D1+D2 strip: https://www.figma.com/api/mcp/asset/0bce13c8-4393-472b-b37d-79b95c9d0eb1
- Snackbar showcase (Sync mock with stacked snackbars): https://www.figma.com/api/mcp/asset/9311a677-7312-426e-8ccf-5763a4a34d19
- Inline-card row (Warning / Info / Error): https://www.figma.com/api/mcp/asset/b36a5aa2-da5c-416a-9e58-d033b92669f9

---

## §12 — Component-to-screen index (dev hand-off)

```
ConflictResolutionDialog (NEW screen, modal route)
  ├─ surfaceVariant Surface 340.dp wide, 16.dp radius, 20.dp padding
  ├─ Title row: titleMedium + IconButton(Close)
  ├─ Subtitle: bodySmall · onSurfaceVariant
  ├─ Version-cells Row (D1: 2× flex-1; D2: 1× fill-width)
  │    └─ FoldioVersionCell (RE-SKINNED — fluid width, optional onClick)
  └─ Buttons Row (D1: 3× flex-1; D2: 2× flex-1)
       ├─ FoldioSecondaryButton ("Keep Mine" / "Keep Both" / "Discard")
       └─ FoldioPrimaryButton ("Use Server" / "Save as new")

SyncScreen.kt (deep-link site, existing)
  ├─ OnConflictRowClick → SyncEvent.OpenConflictResolution(fileId)
  ├─ FoldioInlineCard(WARNING) bound to conflictsCount > 0  (already wired)
  └─ FoldioSnackbar(WARNING + action) on FILE_VERSION_CONFLICT_DETECTED SSE  (NEW)

Post-resolution snackbar
  └─ FoldioSnackbar(SUCCESS / ERROR) via SnackbarHostState
```
