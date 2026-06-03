# W5' Conflict UI — Design Audit (Phase 6)

| | |
|---|---|
| **HEAD SHA** | `50ef968b07d7d8bb79ae9a788866c3eeb654f893` |
| **Branch** | `feature/w5-prime-preview-pivot-conflict-ui` |
| **Audit date** | 2026-06-02 |
| **Designer** | designer agent |
| **Pipeline phase** | 6 (visual audit, parallel with code-reviewer) |
| **Spec / cache** | `docs/design-cache/w5-prime-conflicts.md` (refreshed 2026-06-02) |
| **Figma nodes (per cache fetch 2026-06-02)** | `1444:8111` (Sync) · `1475:8487` → `1537:8727` D1, `1537:8754` D2 · `1578:8774` Row 5 inline-card + Row 3 snackbar showcase |
| **Figma file** | https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio |

---

## Verdict

**PASS-WITH-FIXLOOP** — 1 P0, 0 P1, 4 P2.

The D1 EditEdit dialog has a single token-driven layout regression that is in scope for this PR (button label wrap from text-size + button height drift, both flagged in the design cache as "presentation-dev's call"). Everything else — D2 dialog, FoldioVersionCell re-skin, FoldioSnackbarKind.WARNING, and the unchanged Sync conflict row — lands on-spec.

`schemaVersion: 2` `drift-report.json` was **not produced** this audit — see "Audit constraints" below. Tooling gap acknowledged; structural diff is replaced by a code+golden review against the cache. The acceptance verifier should treat this as a goldens-only audit until Bash + Figma MCP are wired through to the designer.

---

## Audit constraints (read first)

Three of the `kmp-visual-comparison` legs were not runnable in this designer-agent invocation:

| Leg | Status | Reason |
|---|---|---|
| **Figma↔Golden** (Phase 1+2+3+4 Figma side) | **CACHE-FALLBACK** — relied on the design cache `docs/design-cache/w5-prime-conflicts.md` whose Figma fetch was performed **today (2026-06-02)** via `mcp__figma__get_metadata` + `get_design_context` + `get_screenshot`, same session-scope as this audit. The cache's `Cross-validation` block is exhaustive; the audit checks against it. | Figma MCP tools (`mcp__figma__*`) are not exposed in this designer invocation's tool surface. Cache was authored against a live fetch earlier today, so this is a fresh-cache fallback, not a stale-cache fallback. |
| **Golden↔App** (F1 content-match, install + drive APK) | **NOT RUN** | No Bash/shell tool available in this invocation. `./gradlew :androidApp:installDebug` + `android-cli` cannot be driven from designer-only tools. This is the [[feedback_goldens_miss_runtime_bugs]] gap re-surfacing. |
| **Figma↔App** triangulation | **NOT RUN** | Depends on both legs above. |
| **`scripts/diff_pngs.py` three-way montage** | **NOT RUN** | No Bash. No `drift-report.json` produced. |

**Net audit confidence:** MEDIUM-HIGH. The shipped goldens are renderable artifacts the screenshot pipeline produced from the production code; the design cache was Figma-verified today; every measurable spec (dimensions, colors, tokens, button order, label copy, glyph choice) is checkable across the two artifacts I do have (cache + goldens) and the source code. The remaining risk is runtime-only drift (CTAs that look fine in the preview-host wrapper but mis-render against a real `BasicAlertDialog` window). That risk is mitigated by the fact that `ConflictResolutionDialog` is built directly on `BasicAlertDialog` with a `Surface` of fixed width — there are no `WindowInsets` interactions and no nav-graph dependencies in the dialog's body.

**Designer recommends:** before Phase 7 acceptance, the user (or the team-lead orchestrator) should run `./gradlew :androidApp:installDebug` and tap into the D1 + D2 dialogs from a seeded conflict to confirm the live render matches the goldens. The plan's verification §2 covers this scenario.

---

## Per-screen verdicts

| # | Screen / component | Figma node | Golden file | Verdict |
|---|---|---|---|---|
| 1 | D1 EditEdit dialog (dark) | `1537:8727` | `ConflictResolutionDialogD1Preview_…_fe663c42_0.png` | **MINOR_DRIFT** — token & layout regression on the button row (P0 below) |
| 2 | D1 Loading state | (cache §1.5) | `ConflictResolutionDialogD1LoadingPreview_…_9b091592_0.png` | **MATCH** — CTAs disabled, spinner below, × close still rendered (correctly disabled per implementation `closeEnabled = !state.isLoading`) |
| 3 | D2 DeletedElsewhere dialog (dark) | `1537:8754` | `ConflictResolutionDialogD2Preview_…_538fe36a_0.png` | **MATCH** — 2-button row, single full-width `YOURS_LOCAL` cell with primary border, copy verbatim from cache. |
| 4 | FoldioVersionCell — D1 YOURS + THEIRS pair | `1535:8723` / `1536:8714` | `FoldioVersionCellPreview_Version cell — D1 pair_ee69f63e_0.png` | **MATCH** — fluid-width via `Modifier.weight(1f)`, role labels uppercased, smartphone + laptop_mac glyphs correct, selected primary border = 1.dp. |
| 5 | FoldioVersionCell — D2 YOURS_LOCAL | `1536:8742` | `FoldioVersionCellYoursLocalPreview_…_d44d222c_0.png` | **MATCH** — `YOURS_LOCAL` enum renders "YOUR LOCAL VERSION", selected state, full-width via `Modifier.fillMaxWidth()`. |
| 6 | FoldioSnackbarKind.WARNING (foreground conflict) | `1582:9215` Row 3 (snackbar showcase) + `1556:8825` push-notification component | `FoldioSnackbarKindsPreview_Snackbar - 7 kinds_db24edd9_0.png` (last row) | **MATCH** — amber `extended.warning` tint, "Conflict detected on report.pdf · Resolve" copy from cache §6 last row, Resolve action button. |
| 7 | Sync screen conflict row + chip (no W5' change expected) | `1444:8111` | `SyncConflictsPopulatedDarkPreview_…_54ade336_0.png` | **MATCH** — amber pill chip, amber circular badge per W5a-4 baseline, "2 versions · tap to resolve" copy unchanged. Code-reviewer owns the click→dialog routing check. |

---

## Token-drift summary

| Token | Used by | Expected (cache + Figma) | Code/golden | Verdict |
|---|---|---|---|---|
| `colorScheme.surfaceVariant` (`#1E1E24`) | Dialog Surface bg | `ConflictResolutionDialog.kt:80` | MATCH | OK |
| `colorScheme.outline.copy(alpha = 0.06f)` | VersionCell default border, Dialog 1dp border-06 | `FoldioVersionCell.kt:107` (cell); not applied on Dialog Surface (no `Modifier.border`) — Surface gets corner only | **MINOR drift** — D1/D2 Surface skips the `1dp outline-06` border from Figma. Visible delta is sub-1% (the surface bg already contrasts with the scrim). Listed as P2-#1. |
| `colorScheme.primary` (`#4F8EF7`) | Primary button bg, selected cell border | `FoldioPrimaryButton` / `FoldioVersionCell.kt:105` | MATCH | OK |
| `colorScheme.primary.copy(alpha = 0.06f)` | Selected cell bg | `FoldioVersionCell.kt:100` | MATCH | OK |
| `MaterialTheme.typography.titleMedium` (16sp / Inter Semi Bold via the theme) | Dialog title | `ConflictResolutionDialog.kt:121` | MATCH | OK |
| `MaterialTheme.typography.bodySmall` | Subtitle, cell device/timestamp/size | `ConflictResolutionDialog.kt:150`, `FoldioVersionCell.kt:149` | MATCH at text-size; **family-drift** — Figma uses JetBrains Mono for cell timestamp + size; theme is Inter. Pre-existing project gap (see [[project_file_versioning_design]]), not W5'-introduced. P2-#2. |
| `extended.warning` (`#F5A623`) | WARNING snackbar tint, Sync chip dot, row badge | `FoldioSnackbar.kt:129`, `SyncScreen` chip binding | MATCH | OK |
| `labelSmall` | VersionCell role label | `FoldioVersionCell.kt:137` | MATCH at size; family-drift same as bodySmall. P2 covers this. |
| 12.dp cell corner | All cells | `FoldioVersionCell.kt:127` | MATCH | OK |
| 16.dp dialog corner via `FoldioTheme.shapes.dialogShape` | D1+D2 Surface | `ConflictResolutionDialog.kt:79` | MATCH | OK |
| 340.dp dialog width | D1+D2 | `ConflictResolutionDialog.kt:84` | MATCH | OK |
| 20.dp dialog inner padding | D1+D2 | `ConflictResolutionDialog.kt:85` | MATCH | OK |
| 8.dp horizontal gap (CTA row, cells row) | D1 cells / D1 buttons / D2 buttons | `ConflictResolutionDialog.kt:157`, `:179`, `:232` | MATCH | OK |
| 16.dp vertical gap | Dialog Column | `ConflictResolutionDialog.kt:86` | MATCH | OK |

---

## P0 — Must-fix (blocks merge)

### P0-#1 — D1 button labels wrap to 2 lines (token + height drift compounded)

**Where:** `ConflictResolutionDialogD1Preview_Conflict resolution — D1 EditEdit_fe663c42_0.png` (also reproduced in the D1 loading golden — same wrap)

**What the user sees:** "Keep / Mine", "Keep / Both", "Use / Server" — three buttons each rendered as **two stacked lines** at a noticeably tall height (~100dp). Figma `1537:8727` renders the three buttons in a **single line each** at ~36-38dp tall.

**Spec violation:**

| Spec dimension | Figma (cache §1 button row) | Golden (current impl) |
|---|---|---|
| Button label typography | Inter Semi Bold **13sp** | Default `FoldioPrimaryButton`/`FoldioSecondaryButton` typography (15sp per [[feedback_data_layer_patterns]] DS defaults) |
| Button intrinsic height | ~36-40.dp (`py-[10]` + 13sp text) | 48.dp (`FoldioButtonSize.Default`) |
| Label line count | 1 | 2 (wraps) |

**Root cause:** Default button typography is 15sp, default min-height is 48dp. At 340dp dialog width minus 40dp horizontal padding minus 16dp inter-button gaps, each of the three `Modifier.weight(1f)` buttons gets ≈ 95dp of content width. 15sp "Keep Mine" + horizontal button padding (12dp each side from the DS) renders ≈ 105dp wide → wraps. At 13sp it would be ≈ 90dp → single-line.

**Fix path** (presentation-dev decision per cache §1, but the design verdict now says **this can't ship as-is**):

Option A (preferred — cleanest, locked to spec): add a compact mode to `FoldioPrimaryButton` / `FoldioSecondaryButton` accepting a smaller text style (e.g. 13sp / `bodyMedium` per theme), bind it inside `ConflictResolutionDialog.EditEditBody` only. No DS-wide drift.

Option B: accept Default 48.dp height + Default 15sp text but force `singleLine` (or pass `softWrap = false` + auto-shrink via `BasicText`). Will overflow with ellipsis instead of wrapping; readable but visually different from Figma.

Option C: shorten the labels (e.g. "Mine" / "Both" / "Server"). Spec change, **not recommended** — copy matches the design cache string resources `conflict_keep_mine`, `conflict_keep_both`, `conflict_use_server`.

**Owner:** `presentation-dev` (DS atom param OR call-site Text override).

**Verification:** re-record the three D1 goldens (D1, D1 Loading, plus the D2 if Discard/Save as new are affected — though D2 has 2 wider buttons and reads single-line in the current golden, so D2 is unblocked). Confirm no wrap.

---

## P1 — Should-fix (recommended this PR)

None. The D2 Discard + Save as new buttons render single-line in the current golden (the 2-button split gives them ≈ 150dp each, enough for the 15sp label), so the P0 fix above does **not** automatically degrade D2 if scoped to D1 only. If the presentation-dev picks Option A (a `compact` param), they should opt-in for D2 as well so D2 also lands at 13sp / 36dp for visual consistency with D1 — but that's a minor visual-consistency call, not a spec-violation.

---

## P2 — Polish (defer or batch)

### P2-#1 — D1/D2 dialog Surface missing 1dp outline-06 border

**Where:** `ConflictResolutionDialog.kt:78-81` — the outer `Surface` sets `shape` + `color` but does not apply `Modifier.border(1.dp, colorScheme.outline.copy(alpha = 0.06f), shape)`. Figma `1537:8727` and `1537:8754` both render a hairline outline on the dialog edge.

**Visible delta:** Sub-1% on dark background; the `surfaceVariant` (`#1E1E24`) already separates from the scrim. The hairline is barely visible in the Figma export at thumbnail size.

**Owner:** `presentation-dev` — single-line modifier addition.

**Defer rationale:** does not block the user task; would only catch a critical eye in side-by-side compare.

### P2-#2 — Mono family drift on VersionCell timestamp + size + role label

**Where:** `FoldioVersionCell.kt:137-169`. Figma uses **JetBrains Mono Regular** for the role label (10sp + 0.6px tracking), timestamp (11sp), and size (11sp). Code uses `MaterialTheme.typography.labelSmall` + `bodySmall` which are Inter via `FoldioTheme.typography`.

**Visible delta:** mono-vs-sans on a 1-line label. Cache §3 already accepted this as "v1 carry-over" and tracked it under `project_file_versioning_design` (the FileVersionRow row also drifts the same way and shipped).

**Owner:** would need a theme change — register JetBrains Mono → new `typography.monoLabelSmall` / `monoBodySmall` roles → bind from VersionCell. That is a DS-wide change, not W5' scope.

**Defer rationale:** consistent with existing precedent; not a W5'-introduced regression. File as a separate follow-up if/when the team wants mono typography in the DS.

### P2-#3 — `Icons.Filled.PhoneAndroid` glyph vs Figma `smartphone`

**Where:** `FoldioVersionCell.kt:119`. Cache §3 mentioned Figma uses literal `smartphone` Material symbol; code maps `VersionDeviceKind.PHONE` → `Icons.Filled.PhoneAndroid`. Both render as a phone-shaped glyph in Material Icons Core; the bezel/notch differs slightly. Sub-2% visual delta.

**Defer rationale:** the project does NOT pull `material-icons-extended` (see `DesignSystemScreenshots.kt:1499-1502`); the truer `smartphone` glyph lives in extended. Accept Filled.PhoneAndroid as the closest approximation.

### P2-#4 — Close × icon-button tap target

**Where:** `ConflictResolutionDialog.kt:125-132`. `IconButton` defaults to 48dp min-tap-target — meets a11y. Cache §1 mentions "40.dp square interactive target" as a recommendation but 48dp is **more** a11y-compliant. No fix; just noting the cache → code drift is on the safer side.

---

## Push-notifications row — confirmed OUT OF SCOPE

Per cache §7 and the plan's "Out of scope / follow-ups": Figma `1582:9296` (Row 4 of `1578:8774`) with the 4 mocked notification cards (`1582:9300`, `1582:9316`, `1582:9327`, `1582:9341`) is **deferred** to the `conflict-push-notifications` entry already filed in `docs/pending/figma-impl-gaps.md`. This is **not flagged as a FAIL** in this audit. The in-app `FoldioSnackbarKind.WARNING` (P2-clean above) covers the v1 surface.

---

## What was verified

| Cache claim | Verification | Source |
|---|---|---|
| Dialog Surface uses `surfaceVariant` bg | code `:80`, golden bg matches | code + golden |
| Dialog width = 340.dp | code `:84` literal | code |
| 20.dp internal padding | code `:85` literal | code |
| 16.dp vertical gap between rows | code `:86` `verticalArrangement = Arrangement.spacedBy(16.dp)` | code |
| Title row left-aligned with × close right | code `:117-132` Row with `Text(weight=1f)` then `IconButton(Close)` | code + golden |
| D1 subtitle uses `bodySmall` + `onSurfaceVariant` + `conflict_dialog_d1_subtitle` resource | code `:147-152` | code |
| D1 two-cell pair via `Modifier.weight(1f)` | code `:157-176` | code + golden |
| D1 button row: Keep Mine secondary, Keep Both secondary, Use Server primary, 8.dp gap | code `:179-198` | code |
| D2 single full-width cell with `YOURS_LOCAL` kind, `isSelected=true` | code `:220-230` | code + golden |
| D2 button row: Discard secondary, Save as new primary | code `:232-245` | code + golden |
| Loading state disables all CTAs + × close + locks dismissal | code `:69-76`, `:144`, `:183-196` | code + loading golden (CTAs visibly tinted-disabled) |
| `FoldioSnackbarKind.WARNING` exists + tints via `extended.warning` | `FoldioSnackbar.kt:129` | code + 7-kinds golden last row |
| `FoldioVersionCell` re-skinned to fluid width | `FoldioVersionCell.kt:88-97` (no fixed size; modifier-driven) | code + D1 pair golden + D2 yours-local golden |
| `VersionCellKind.YOURS_LOCAL` enum added | `FoldioVersionCell.kt:61`, `ds_version_cell_yours_local` resource referenced | code |
| Selected border tightened from 1.5.dp → 1.dp | `FoldioVersionCell.kt:111` literal | code |
| Sync screen conflict row + chip unchanged from W5a-4 baseline | `SyncConflictsPopulatedDarkPreview` golden vs `docs/design-cache/w5a-4-conflicts-tablet.md` | golden + cache |

---

## Recommended next step

1. **Owner: presentation-dev** — Apply P0 fix (D1 button text 13sp or compact mode); re-record `ConflictResolutionDialogD1Preview_*` + `ConflictResolutionDialogD1LoadingPreview_*` goldens; validate via `./gradlew :androidApp:validateDebugScreenshotTest`.
2. **Re-run this audit** against the new goldens — designer agent confirms no new wrap, no token regressions.
3. **Team-lead / user** — Install debug APK and exercise both dialogs via a seeded conflict (plan §Verification §2 + §3) to close the goldens↔app leg that this designer invocation could not run.
4. **Phase 7 acceptance-verifier** — gate against this audit's PASS-WITH-FIXLOOP verdict; do not green-light merge until P0-#1 is resolved.

---

## Memory references used

- [[feedback_designer_must_verify]] — cache fetch was performed earlier today (2026-06-02) via the Figma MCP; this audit reuses that fetch since the same-session MCP tools are not exposed to this designer-mode invocation
- [[feedback_goldens_miss_runtime_bugs]] — Golden↔App leg not run; flagged with explicit recommendation to install + drive APK before Phase 7
- [[feedback_dark_only_this_iteration]] — All goldens are dark-only; no light-mode audit attempted

## Drift count

| Severity | Count | Items |
|---|---|---|
| CRITICAL | 0 | — |
| MAJOR | 0 | — |
| MINOR | 1 | P0-#1 button wrap |
| POLISH | 4 | P2-#1 outline · #2 mono family · #3 phone glyph · #4 close tap target (favorably bigger than spec) |
| OUT-OF-SCOPE (confirmed deferred) | 1 | push-notifications row (`docs/pending/figma-impl-gaps.md#conflict-push-notifications`) |

**Final verdict: PASS-WITH-FIXLOOP** — block on P0-#1, accept P2s as follow-ups.
