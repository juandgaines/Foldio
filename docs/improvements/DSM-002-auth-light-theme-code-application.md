---
id: DSM-002
slug: auth-light-theme-code-application
severity: High
track: DS Migration
stacks_on: DSM-001
reported_at: 2026-04-11
---

# DSM-002: Auth flow light-mode migration

## Context

DSM-001 applied the light-theme contrast overrides to `FoldioColors.kt` and fixed the DS component color bindings for non-auth surfaces, but it deferred the entire auth flow as `SPECIAL_CASE` on the basis of a wave-1 KDoc in `FoldioTheme.kt:49-57` that claims auth screens "always render on `FoldioNearBlack` with `FoldioNearWhite` text". That KDoc predates the 2026-04-10 Figma light-theme mirror. Light-mode Figma page `309:2` (Splash, Onboarding & Auth) is a fully variable-bound mirror of dark `1:705`, and every auth screen in it renders on `#F8F8FA var=background` with `#0F0F11 var=onSurface` text — the auth flow is NOT dark-only in Figma.

DSM-002 closes that gap. It covers 8 code files: `FoldioTheme.kt`, `FoldioColors.kt`, 2 DS components (`FoldioSegmentedToggle`, `FoldioTextFields`), 4 auth screens (`OnboardingScreen`, `LoginScreen`, `RegisterScreen`, `ForgotPasswordScreen`, `ResetPasswordScreen`), and 1 decorative asset file (`OnboardingIllustrations`). It also removes the now-redundant auth palette from `FoldioColors.kt` and deletes the `AuthTheme` wrapper per Decision 1. Canonical reference: `docs/design-cache/light-theme.md` § "Light pages created" row 1 (`309:2`), plus the live Figma variable bindings captured during this audit via `mcp__figma__use_figma`. All contrast values were fixed by DSM-001's prior work on `onPrimary` = `#0F0F11` and `onSurfaceVariant` = `#5A5A68` — DSM-002 is a pure binding migration that now gets to consume those tokens.

## 1. AuthTheme disposition

**Recommended: Option (a) — delete `AuthTheme` entirely.**

Rationale:
- The sole purpose of `AuthTheme` is `FoldioTheme(darkTheme = true, content = content)` (see `FoldioTheme.kt:60-62`). It exists to force dark. Light Figma `309:2` is explicit evidence that the design intent is now "auth flow follows the system theme" — so the wrapper's entire reason to exist is gone.
- The call sites (`AuthNavGraph.kt:42, :62, :76, :93, :107`) are simple 3-line wraps that can be deleted with zero domain impact. The root `App.kt` already calls `FoldioTheme` (see `App.kt:37` referenced in DSM-001 context), so all 5 auth routes will inherit the system-theme-driven scheme automatically.
- Keeping a semantic wrapper (option b) adds a dead API surface with no behavior — future readers will wonder what it's for, and the next designer task will propose deleting it anyway.
- Option (c) (default-to-system) keeps `AuthTheme` existing but makes it a no-op; same dead-API concern plus it leaves the wave-1 KDoc misleadingly in place.

**Rejected alternatives:**
- **(b) Repurpose as a semantic no-op wrapper.** Rejected because `FoldioAuthTypography` (the only auth-specific theme extension) is already provided by the root `FoldioTheme` unconditionally (`FoldioTheme.kt:32, :38`) — there is no auth-only theme payload left to wrap. The wrapper would be structurally empty.
- **(c) Change to `AuthTheme(darkTheme = isSystemInDarkTheme())`.** Rejected because it leaves the split between "auth theming" and "the rest of the app" as a concept in the codebase while simultaneously making that split do nothing. This is the worst of both worlds — it preserves the cognitive overhead without any of the functional benefit.

**Ground-truth evidence:** the Figma MCP audit of `309:2` returned the variable collection binding set `{background, surface, surfaceVariant, onSurface, onSurfaceVariant, outline, primary, error, tertiary, extended/success, extended/warning}` — the exact same collection used by `311:2` Home, `312:2` Browse, `316:2` Settings, etc. There is no `auth/*` variable namespace. The design system treats auth like any other feature screen. See `docs/design-cache/light-theme.md:16` (`309:2` with 286 fills + 20 strokes all bound to `Foldio Colors`) and `docs/design-cache/light-theme.md:69-81` (same `Foldio Colors` collection consumed by all 11 light pages).

## 2. Auth-palette constant → MaterialTheme token mapping

All 6 constants live in `FoldioColors.kt:26-31`. All have direct 1:1 equivalents in `MaterialTheme.colorScheme.*`. The table reconciles each against both the dark source page `1:705` (no variable binding, raw hex in clone root) and the light mirror `309:2` (variable-bound) captured live via Figma MCP.

| Constant | Current value | Light-mode target | Dark-mode target | Figma 309:2 evidence | Dark 1:705 evidence | Deletable after migration? |
|---|---|---|---|---|---|---|
| `FoldioNearBlack` | `#0F0F11` | `MaterialTheme.colorScheme.onSurface` | `MaterialTheme.colorScheme.onSurface` | Body text, Foldio wordmark, filled text-field input, back arrow all bound to `#0F0F11 var=onSurface` on `309:91, 309:95, 309:126, 309:137, 309:216, 309:283` | N/A — zero source usages today (see § 7.1.0). Exists only as a definition on `FoldioColors.kt:26` and in a KDoc comment on `FoldioTheme.kt:51`. | **YES** — delete the constant, the import in nothing, and remove the KDoc reference |
| `FoldioDarkCharcoal` | `#1A1A1F` | `MaterialTheme.colorScheme.surface` | `MaterialTheme.colorScheme.surface` | Filled text-field bg = `#ffffff var=surface` at `309:101, 309:107, 309:141, 309:147, 309:176, 309:182, 309:226, 309:238, 309:293, 309:331, 309:356, 309:389, 309:395`. Segmented toggle container = `#ffffff var=surface` at `309:93, 309:128, 309:168, 309:218` | Text-field bg = `#1A1A1F` (= dark `surface`) at `1:830, 1:838`. Toggle container = `#1A1A1F` (= dark `surface`) at `1:819` | **YES** — no remaining usages after migration |
| `FoldioElevatedCharcoal` | `#222228` | `MaterialTheme.colorScheme.surfaceVariant` | `MaterialTheme.colorScheme.surfaceVariant` | Segmented toggle active tab = `#f0f0f5 var=surfaceVariant` at `309:94, 309:129, 309:171, 309:221` | Active tab = `#222228` (= dark `surfaceVariant`) at `1:820` | **YES** — no remaining usages after migration |
| `FoldioSubtleDark` | `#2A2A32` | `MaterialTheme.colorScheme.outline` | `MaterialTheme.colorScheme.outline` | Text-field default border = `#e4e4ea var=outline` at `309:101, 309:141, 309:176, 309:226, 309:238, 309:356, 309:389, 309:395`. Onboarding inactive dot = same `outline` token at `309:22, 309:23, 309:44, 309:46, 309:65, 309:66` | Text-field default border = `#2A2A32` (= dark `outline`) at `1:830`. Onboarding inactive dot = same. | **YES** — no remaining usages after migration |
| `FoldioMutedGray` | `#8E8E9A` | `MaterialTheme.colorScheme.onSurfaceVariant` | `MaterialTheme.colorScheme.onSurfaceVariant` | Labels (EMAIL, PASSWORD, PASSPHRASE), placeholders, inactive toggle text, onboarding subtitles, visibility-off icon tint, Skip button — all bound to `#5a5a68 var=onSurfaceVariant` at `309:97, 309:100, 309:106, 309:132, 309:140, 309:146, 309:175, 309:181, 309:220, 309:225, 309:237, 309:289, 309:292, 309:311, 309:317, 309:326, 309:330, 309:335, 309:355, 309:360, 309:388, 309:394, 309:414, 309:417` | Same role = `#8E8E9A` (= dark `onSurfaceVariant`) at `1:821-824, 1:828, 1:836` | **YES** — no remaining usages after migration |
| `FoldioNearWhite` | `#F2F2F7` | `MaterialTheme.colorScheme.onSurface` | `MaterialTheme.colorScheme.onSurface` | Text-field input text, back arrow, Foldio wordmark, section headers — all bound to `#0f0f11 var=onSurface` at `309:91, 309:126, 309:166, 309:216, 309:283, 309:287, 309:295, 309:308, 309:324, 309:333, 309:358, 309:382, 309:391, 309:397` | Same role = `#F2F2F7` (= dark `onSurface`) at `1:816, 1:821, 1:846` | **YES** — no remaining usages after migration |

**Notes on the mapping:**

1. **`FoldioNearBlack` is already functionally dead.** The grep in § 7 confirms zero call-sites in `composeApp/src` beyond its declaration and a KDoc reference. It was never actually used in code — the auth screens' background relies on `FoldioTheme`'s `background` token (via `FoldioScaffold`). DSM-002 deletes both the dead constant and the KDoc mention.
2. **`FoldioNearWhite` and `FoldioNearBlack` both map to `onSurface`.** That's correct: in dark mode `onSurface = #F2F2F7` (what was `FoldioNearWhite`) and in light mode `onSurface = #0F0F11` (what was `FoldioNearBlack`). The two auth constants are literally the two mode values of the same token, which is why the current auth palette is redundant.
3. **`FoldioDarkCharcoal` maps to `surface`, not `surfaceVariant`.** DSM-001 § 3 briefly mentioned "filled text-field bg" — the natural reading might be that "filled = surfaceVariant", but the Figma evidence shows the filled bg is explicitly `var=surface` on every auth screen. It's `surface` in both modes (`#FFFFFF` light / `#1A1A1F` dark). Getting this wrong would invert the text-field background hierarchy.
4. **Primary button label.** DSM-001 already routes `FoldioPrimaryButton`'s content color through `MaterialTheme.colorScheme.onPrimary` and applied the `onPrimary = #0F0F11` override. On auth screens this means the "Sign In" / "Create Account" button labels will render dark on blue in light mode (6.45:1 contrast). Figma `309:113, 309:153, 309:205, 309:261, 309:297, 309:371, 309:404, 309:419` bind button labels to `var=onSurface` rather than `var=onPrimary` — this is the semantic quirk documented in `docs/design-cache/light-theme.md:148-149`. It does not matter for migration because `onSurface` and `onPrimary` both resolve to `#0F0F11` in light and both resolve to `#F2F2F7`/`#FFFFFF` in dark. The code binding through `onPrimary` is semantically correct and DSM-001 already handled it.

## 3. Per-file migration plan

### 3.1 FoldioTheme.kt

Delete the `AuthTheme` composable entirely (Decision 1 option a). Remove the KDoc reference to `FoldioNearBlack` and `FoldioNearWhite` on line 51-52. Strip the unused imports if any become dead.

Proposed diff sketch:

```kotlin
// File: composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioTheme.kt

// REMOVE the entire block lines 48-62:
// /**
//  * Wrapper theme that forces the auth flow into dark mode regardless of
//  * system setting. Per Figma, every auth screen (...) always renders on
//  * [FoldioNearBlack] with [FoldioNearWhite] text. (...)
//  */
// @Composable
// fun AuthTheme(content: @Composable () -> Unit) {
//     FoldioTheme(darkTheme = true, content = content)
// }

// Keep FoldioTheme object (lines 9-21) and FoldioTheme(darkTheme, content) composable (lines 23-46) unchanged.
```

The `FoldioTheme` object (lines 9-21) and the main `FoldioTheme` composable (lines 23-46) stay byte-identical. No new code is added.

### 3.2 FoldioColors.kt

Three changes:

1. **Delete lines 20-31** — the entire "Auth-specific neutral palette" block including its 8 comment lines and 6 constant declarations.
2. **Delete no other lines.** The light/dark schemes defined at lines 74-127 are already correct (DSM-001 ensured parity). The extended-colors block at lines 131-164 is unrelated.
3. **Optional:** add a brief comment in place of the deleted block noting that the auth flow now consumes `MaterialTheme.colorScheme.*` like every other feature, with a link to DSM-002 for historical context.

Proposed diff sketch:

```kotlin
// File: composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt

// DELETE lines 20-31:
// // Auth-specific neutral palette (Figma dark auth flow).
// // These tokens are referenced directly by auth-only components when the
// // Material ColorScheme slot does not express the exact surface we need.
// // The auth flow is dark-mode-only (see AuthTheme in FoldioTheme.kt), so a
// // single literal per token is sufficient.
// // Source: docs/design-cache/auth-pixel-delta.md "Required new design system tokens".
// val FoldioNearBlack = Color(0xFF0F0F11)
// val FoldioDarkCharcoal = Color(0xFF1A1A1F)
// val FoldioElevatedCharcoal = Color(0xFF222228)
// val FoldioSubtleDark = Color(0xFF2A2A32)
// val FoldioMutedGray = Color(0xFF8E8E9A)
// val FoldioNearWhite = Color(0xFFF2F2F7)
```

**Dark scheme check:** `FoldioDarkColorScheme` at lines 102-127 is not touched. DSM-001's established regression checkpoint (dark scheme byte-identical before/after) still applies.

### 3.3 FoldioSegmentedToggle.kt

Replace 4 literal color references with `MaterialTheme.colorScheme.*` tokens. Remove 4 auth-palette imports. Delete the "auth-only" KDoc hazard block because the component is now theme-adaptive. Rewrite the KDoc body to describe the light/dark behaviour.

Per-line migration table:

| Line | Current binding | Target binding |
|---|---|---|
| `:18` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioDarkCharcoal` | (delete) |
| `:19` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioElevatedCharcoal` | (delete) |
| `:20` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray` | (delete) |
| `:21` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite` | (delete) |
| new import | — | `import androidx.compose.material3.MaterialTheme` |
| `:25-42` KDoc | "Auth-only segmented toggle used inside `AuthTheme`..." + "Do not use this component outside of `AuthTheme`" | rewrite to: "Segmented toggle used on the auth flow tabs (Sign In / Create Account). Adapts to light/dark via `MaterialTheme.colorScheme` (`surface` container / `surfaceVariant` active tab / `onSurface` active label / `onSurfaceVariant` inactive label). Figma ref `309:93-96` (light) / `1:819-824` (dark)." |
| `:55` | `.background(FoldioDarkCharcoal, FoldioTheme.shapes.fieldShape)` | `.background(MaterialTheme.colorScheme.surface, FoldioTheme.shapes.fieldShape)` |
| `:67` | `color = if (isSelected) FoldioElevatedCharcoal else Color.Transparent` | `color = if (isSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent` |
| `:76` | `color = if (isSelected) FoldioNearWhite else FoldioMutedGray` | `color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant` |

**Verification:** Figma `309:94` (light active tab fill) = `#f0f0f5 var=surfaceVariant`. Figma `309:95` (light active tab label) = `#0f0f11 var=onSurface`. Figma `309:97` (light inactive label) = `#5a5a68 var=onSurfaceVariant`. Figma `309:93` (light container) = `#ffffff var=surface`. Dark parity verified on `1:819-824`.

### 3.4 FoldioTextFields.kt (filled auth variant)

This is the most invasive single file. 14 literal-color references to migrate, 4 imports to drop, 2 KDoc blocks to rewrite. **Keep a single theme-adaptive component; do not fork.** The Figma light and dark "filled text field" are the same component with different mode values — both render a `surface`-filled field with an `outline` default border that transitions to `primary` on focus and `error` on invalid. There is no separate light variant in Figma.

Per-line migration table:

| Line | Current binding | Target binding |
|---|---|---|
| `:36-39` imports | `FoldioDarkCharcoal, FoldioMutedGray, FoldioNearWhite, FoldioSubtleDark` | (all 4 deleted) |
| `:42-67` KDoc on `FoldioTextField` | "Auth-only filled text field used inside `AuthTheme`..." | rewrite to: "Auth filled text field. Adapts to light/dark via `MaterialTheme.colorScheme`. Filled `surface` background with `outline` default border transitioning to `primary` on focus and `error` on invalid. Uppercase `onSurfaceVariant` label above the field. Figma ref `309:99-102` (light)." |
| `:91` borderColor default | `else -> FoldioSubtleDark` | `else -> MaterialTheme.colorScheme.outline` |
| `:99` label color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |
| `:115` field bg | `.background(FoldioDarkCharcoal)` | `.background(MaterialTheme.colorScheme.surface)` |
| `:131` placeholder color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |
| `:140` leading icon tint | `tint = FoldioMutedGray,` | `tint = MaterialTheme.colorScheme.onSurfaceVariant,` |
| `:155` `focusedTextColor` | `FoldioNearWhite` | `MaterialTheme.colorScheme.onSurface` |
| `:156` `unfocusedTextColor` | `FoldioNearWhite` | `MaterialTheme.colorScheme.onSurface` |
| `:157` `disabledTextColor` | `FoldioNearWhite.copy(alpha = 0.5f)` | `MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)` |
| `:158` `errorTextColor` | `FoldioNearWhite` | `MaterialTheme.colorScheme.onSurface` |
| `:161` `focusedPlaceholderColor` | `FoldioMutedGray` | `MaterialTheme.colorScheme.onSurfaceVariant` |
| `:162` `unfocusedPlaceholderColor` | `FoldioMutedGray` | `MaterialTheme.colorScheme.onSurfaceVariant` |
| `:163` `disabledPlaceholderColor` | `FoldioMutedGray` | `MaterialTheme.colorScheme.onSurfaceVariant` |
| `:164` `errorPlaceholderColor` | `FoldioMutedGray` | `MaterialTheme.colorScheme.onSurfaceVariant` |
| `:191-202` KDoc on `FoldioPasswordTextField` | "Auth-only password variant... uses auth palette ([FoldioMutedGray])" | rewrite: "Password variant of [FoldioTextField]. Visibility-toggle icon tint follows `onSurfaceVariant`. Figma ref `309:334-335` (light visibility_off)." |
| `:240` visibility toggle tint | `tint = FoldioMutedGray,` | `tint = MaterialTheme.colorScheme.onSurfaceVariant,` |

**Decision confirmation:** keep one component, theme-adapt via `MaterialTheme.colorScheme`. Ground truth: Figma light `309:101` (default border: `var=outline`), `309:107` (focused: `var=primary`), `309:147` (error: `var=error`), `309:141` (default bg: `var=surface`), `309:100` (label: `var=onSurfaceVariant`), `309:132` (placeholder: `var=onSurfaceVariant`), `309:335` (visibility icon: `var=onSurfaceVariant`) — every light binding maps to a token that already resolves correctly in both modes. No fork needed.

**Note on `TextFieldDefaults.colors`:** lines 147-164 call this inside the composable body, which means `MaterialTheme.colorScheme` is already available in the call context. No additional import changes beyond removing the 4 auth-palette ones.

### 3.5 OnboardingIllustrations.kt

**Decision 3 recommendation: option (iv) — keep the literal colors but relocate them into a feature-scoped private palette, decoupled from the shared auth palette.**

Rationale from Figma ground truth:
- Figma `309:33, 309:54, 309:75` (light onboarding illustration containers) hold `IMAGE` fills — raster PNGs, not vector + variable-bound nodes. There is no "theme-adaptive onboarding illustration" in Figma.
- The raster images embedded in the light Figma clone are the **same dark-palette images** used in the dark source page. When the light page was deep-cloned, image fills were not (and cannot be) variable-rebound.
- The hand-coded `Canvas` drawings in `OnboardingIllustrations.kt` are a deliberate fallback for missing vector exports (see file KDoc at `:29-40`, which explicitly says "these are not pixel-perfect exports from Figma"). They're illustration tiles with their own internal contrast, placed on whatever screen background the caller uses.
- In the current code they sit on the dark auth background (`#0F0F11`). After DSM-002 removes `AuthTheme`, the onboarding screen will render on the light `background` (`#F8F8FA`) in light mode — but the illustration tiles each start with their own `drawRoundRect(FoldioDarkCharcoal)` backdrop at the disc level (see `:62, :175, :259`), so they remain visually correct as self-contained tiles on either theme. (This is exactly what the Figma light screenshot confirms — the illustrations still have dark backdrops in light mode.)

**Why not the other three options:**
- **Option (i) — migrate to `MaterialTheme.colorScheme.*`.** Rejected because the illustrations are **decorative tiles with their own palette**, not theme-consuming UI. Mapping the dark-disc backdrop to `surface` would make the tile background invert in light mode (white), which would wipe out the blue/purple cards against an equally light background. The Figma evidence (rasters still showing dark discs in light mode) is clear that the illustrations are NOT theme-adapted.
- **Option (ii) — parameterize each illustration with light/dark variant colors.** Rejected because there is no "light illustration palette" in Figma — the raster fills are still the dark version. Inventing a light variant from scratch is out of scope for a DS migration; it needs new Figma assets.
- **Option (iii) — create two sets of illustrations.** Rejected for the same reason: requires new Figma work by a designer; out of DSM-002 scope.

**Proposed change:** move the 7 palette references (`FoldioDarkCharcoal`, `FoldioElevatedCharcoal`, `FoldioMutedGray`, `FoldioNearWhite`, `FoldioSubtleDark`, plus the existing brand references `FoldioAccent`, `FoldioPrimary`, `FoldioSuccess` which already come from the non-auth palette) into file-private `val`s at the top of `OnboardingIllustrations.kt`, defined with raw hex values that carry their own intent. This preserves the current visuals exactly while decoupling the file from the auth constants that are about to be deleted from `FoldioColors.kt`.

Proposed file-private palette (no functional change):

```kotlin
// File-private illustration palette. Decorative tiles with their own internal
// contrast — NOT theme-adaptive. The tiles render correctly on both light and
// dark backgrounds because each starts with its own disc backdrop. Figma art
// uses raster PNGs so these hex values are authoritative for the code version.
// See Figma 309:33/309:54/309:75 (light raster) and 1:721/1:749/1:775 (dark).
private val IllustrationTileBackground = Color(0xFF1A1A1F) // disc backdrop
private val IllustrationElevatedChip = Color(0xFF222228)   // phone / laptop chips
private val IllustrationMutedDetail = Color(0xFF2A2A32)    // laptop base bar
private val IllustrationHighlight = Color(0xFFF2F2F7)      // file-line highlights, keyhole
private val IllustrationSignal = Color(0xFF8E8E9A)         // dashed signal arcs
```

Then replace the 7 auth-palette references with these file-private constants. The 3 brand references (`FoldioAccent`, `FoldioPrimary`, `FoldioSuccess`) already live in the non-auth section of `FoldioColors.kt` (`:13-18`) and are theme-mode-agnostic brand hexes — leave them untouched.

**File-private palette → existing usage mapping:**

| Existing auth-palette use | New file-private const | Reference lines |
|---|---|---|
| `FoldioDarkCharcoal` disc backdrop | `IllustrationTileBackground` | `:63`, `:176`, `:260` |
| `FoldioElevatedCharcoal` phone body, laptop body | `IllustrationElevatedChip` | `:102`, `:120` |
| `FoldioSubtleDark` laptop base bar | `IllustrationMutedDetail` | `:133` |
| `FoldioNearWhite` file lines, keyhole glyphs | `IllustrationHighlight` | `:81`, `:94`, `:309`, `:314` |
| `FoldioMutedGray` signal arc | `IllustrationSignal` | `:228` |

**Scope estimate:** ~15 lines of import/constant changes + 9 site replacements + 1 KDoc update to note the tile-palette intent. No per-line table because the remaining drawing logic (geometry, stroke widths, path construction) is out of scope — this file gets no behavior changes.

### 3.6 OnboardingScreen.kt

Per-line migration table:

| Line | Current binding | Target binding |
|---|---|---|
| `:35` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray` | (delete) |
| `:37` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioSubtleDark` | (delete) |
| `:144` Skip button label color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |
| `:198` onboarding subtitle color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |
| `:247` inactive page-indicator dot | `else FoldioSubtleDark` | `else MaterialTheme.colorScheme.outline` |

**Ground truth:**
- Figma `309:34, 309:35` (Skip button in light): section label is `onSurfaceVariant`, not a raw constant. The Skip text on the onboarding header matches the Row 2 EMAIL-style label treatment → `onSurfaceVariant`.
- Figma `309:29` (onboarding subtitle light): `#5a5a68 var=onSurfaceVariant`.
- Figma `309:22, 309:23` (inactive onboarding dots in light): bound to `var=outline` (same `#e4e4ea` as default text-field border). Dark counterpart `1:713, 1:714` use `#2A2A32` = dark `outline`.

**Also retained as-is:** `:185` (`onBackground`) and `:36` / `:246` which import `FoldioPrimary` — these are brand/non-auth references that DSM-002 does not touch.

Wait, let me verify the active page-indicator dot reference at `:246`. Current: `if (isActive) FoldioPrimary else FoldioSubtleDark`. `FoldioPrimary` is at `FoldioColors.kt:13` — that's the non-auth brand constant (`#4F8EF7`). It's NOT in the deletion list in § 3.2, so `FoldioPrimary` stays. Only `FoldioSubtleDark` at `:247` needs to change (to `MaterialTheme.colorScheme.outline`).

**Consider using `primary` token instead of `FoldioPrimary`.** Technically `MaterialTheme.colorScheme.primary` would be idiomatic, but this is out of DSM-002 scope because DSM-001 explicitly kept the brand-constant form acceptable as a pass-through (`FoldioPrimary` and `MaterialTheme.colorScheme.primary` resolve to the same hex in both modes). Leave `FoldioPrimary` on `:246` alone — it's a semantically-correct non-auth reference and changing it would be scope creep.

### 3.7 LoginScreen.kt

Per-line migration table:

| Line | Current binding | Target binding |
|---|---|---|
| `:37` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioAccent` | leave (DSM-001 marked this as SPECIAL_CASE but it's a brand constant, not an auth-palette constant) |

Wait — `FoldioAccent` is `FoldioColors.kt:17`, in the "Figma semantic accent colors" block (lines 13-18), NOT the auth-palette block (lines 26-31). It's equivalent to `MaterialTheme.colorScheme.tertiary` (see `FoldioColors.kt:84, :111` where `tertiary = FoldioAccent`). It is NOT being deleted in § 3.2. DSM-001 § 4 labelling it as "SPECIAL_CASE — auth logo" conflated "this is in an auth file" with "this is an auth-palette constant".

**LoginScreen.kt has ZERO auth-palette references** — all 6 dangerous constants are absent from the file. A grep confirms: `LoginScreen.kt` imports `FoldioAccent` and `FoldioTheme` from `core.designsystem.theme`, nothing else from that package.

Optional DSM-002 hygiene — migrate `:125` to the idiomatic token:

| Line | Current binding | Target binding (optional) |
|---|---|---|
| `:37` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioAccent` | `import androidx.compose.material3.MaterialTheme` (if not already imported; it IS already imported on `:17`) |
| `:125` Folder icon tint | `tint = FoldioAccent,` | `tint = MaterialTheme.colorScheme.tertiary,` |

**Recommendation: include this optional migration in DSM-002.** It's a 1-line change that brings the file fully into `MaterialTheme` consumption and matches the Figma binding `#9b6feb var=tertiary` on `309:89, 309:124, 309:164, 309:214, 309:322, 309:380`. Keeping `FoldioAccent` works at runtime but perpetuates the "mix of literal constants and theme tokens" pattern that the DS migration is trying to eliminate in the auth flow.

**All other references in LoginScreen.kt are CORRECT:** `:136` (`onBackground`), `:203` (`primary`), `:221` (`error`). Leave untouched.

### 3.8 RegisterScreen.kt

Per-line migration table — symmetric to LoginScreen.kt:

| Line | Current binding | Target binding (optional hygiene) |
|---|---|---|
| `:33` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioAccent` | (delete if migrating `:114`) |
| `:114` Folder icon tint | `tint = FoldioAccent,` | `tint = MaterialTheme.colorScheme.tertiary,` |

**All other references in RegisterScreen.kt are CORRECT:** `:125` (`onBackground`), `:187` (`error`). Leave untouched.

### 3.9 ForgotPasswordScreen.kt

Per-line migration table:

| Line | Current binding | Target binding |
|---|---|---|
| `:44` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray` | (delete) |
| `:45` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite` | (delete) |
| `:125` back-arrow icon tint | `tint = FoldioNearWhite,` | `tint = MaterialTheme.colorScheme.onSurface,` |
| `:175` subtitle color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |
| `:272` email-sent body color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |

**Ground truth:**
- Figma `309:283` (back_arrow tint light): `#0f0f11 var=onSurface`. Dark `1:1079`: `#F2F2F7` (= dark `onSurface`). Both modes → `onSurface`.
- Figma `309:289` (reset subtitle light): `#5a5a68 var=onSurfaceVariant`. Same on every body-copy subtitle across the auth screens.
- Figma `309:311` (email-sent description light): `#5a5a68 var=onSurfaceVariant`.

**All other references in ForgotPasswordScreen.kt are CORRECT:** `:165` (`onBackground`), `:197` (`error`), `:233` (`primary`), `:239` (`onPrimary` — already correct per DSM-001), `:251`, `:265` (`onBackground`), `:285` (`primary`). Leave untouched.

### 3.10 ResetPasswordScreen.kt

Per-line migration table:

| Line | Current binding | Target binding |
|---|---|---|
| `:38` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray` | (delete) |
| `:39` import | `import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite` | (delete) |
| `:109` back-arrow icon tint | `tint = FoldioNearWhite,` | `tint = MaterialTheme.colorScheme.onSurface,` |
| `:132` subtitle color | `color = FoldioMutedGray,` | `color = MaterialTheme.colorScheme.onSurfaceVariant,` |

**Already migrated by DSM-001 — do NOT re-migrate:**
- `:238` — `val tint = if (matches) MaterialTheme.colorScheme.extended.success else MaterialTheme.colorScheme.error` — confirmed in the file read on 2026-04-11. The binding is correct and theme-adaptive. This was the one WRONG entry in DSM-001 § 4 that has been fixed.

**All other references are CORRECT:** `:121` (`onBackground`), `:215` (`primary`), the `PasswordMatchIndicator` logic at `:236-262` is fully theme-adaptive.

### 3.11 AuthNavGraph.kt

Per Decision 1 option (a), remove all five `AuthTheme { ... }` wrappers. Each route composable becomes the bare content inside `composable<Route> { ... }` block. Remove the import.

Proposed diff sketch:

```kotlin
// File: composeApp/src/commonMain/kotlin/com/plcoding/foldio/navigation/AuthNavGraph.kt

// Remove line 18:
// import com.plcoding.foldio.core.designsystem.theme.AuthTheme

// Rewrite lines 37-128: unwrap each `AuthTheme { ... }` block.
// Example for LoginRoute (lines 41-60):
composable<LoginRoute> {
    val viewModel = koinViewModel<LoginViewModel>()
    LoginScreenRoot(
        viewModel = viewModel,
        onLoginSuccess = { /* handled by root session gate */ },
        onNavigateToRegister = { navController.navigate(RegisterRoute) },
        onNavigateToForgotPassword = { navController.navigate(ForgotPasswordRoute) }
    )
}
// Same unwrap pattern for RegisterRoute, OnboardingRoute, ForgotPasswordRoute, ResetPasswordRoute.

// Also update the comment on lines 38-40 which currently says
// "Every auth screen is wrapped in [AuthTheme] so the flow renders on
// Figma's dark palette (#0F0F11 background, #F2F2F7 text) regardless
// of the device system theme."
// Replace with a note that auth screens now follow the system theme, matching
// Figma light page 309:2 / dark page 1:705.
```

This change results in a net −15 lines (5 × `AuthTheme { ... }` wrap + 5 closing `}` + 1 import + 1 comment block).

## 4. Test impact

Re-ran the DSM-001 § 6 grep with the exact pattern from that run:

```
Grep(pattern='FoldioNearBlack|FoldioDarkCharcoal|FoldioElevatedCharcoal|FoldioSubtleDark|FoldioMutedGray|FoldioNearWhite', path='composeApp/src/commonTest', output_mode='files_with_matches')
→ No files found
```

Zero test files reference any auth-palette constant. Zero test files reference `AuthTheme`. Per hard rule 11 (existing tests locked baseline), no test file should change during Phase 3. A color-binding refresh does not legitimately change any test contract.

**Also flagged:** `Grep AuthTheme` across `composeApp/src/commonMain` returns only the definition (`FoldioTheme.kt:60`), the import + 5 call sites in `AuthNavGraph.kt`, and KDoc mentions in `FoldioColors.kt`, `FoldioTextFields.kt`, `FoldioSegmentedToggle.kt`. No test references. Safe to delete without any test suite impact.

## 5. Risk / rollout ordering

Ordered highest blast radius first. The key migration risk in DSM-002 is NOT value changes (all tokens already exist and DSM-001's contrast work means they all resolve to correct hex values). The risk is that removing `AuthTheme` is a structural change that could subtly affect how the auth flow composes against the root `FoldioTheme`. Ordering addresses this with the structural changes first, followed by the leaf component bindings.

### 5.1 AuthNavGraph.kt — remove `AuthTheme` wrappers (HIGHEST risk)

**Why highest:** this is the one change that actually flips the auth screens from dark-forced to system-theme-following. If anything breaks visually, this is the suspect. Pair it with 5.2 (delete the `AuthTheme` function) in the same commit — the wrapper's removal and the call-site cleanup MUST land atomically, because a single lingering `AuthTheme { ... }` call would still be forcing dark on one route and create a mixed-mode flow.

Risk mitigations:
- Manual visual check per route after build: Login, Register, Onboarding, ForgotPassword, ResetPassword — each in both light and dark mode.
- Build command: `./gradlew :composeApp:assembleDebug` must pass clean.
- The root `App.kt` already calls `FoldioTheme(darkTheme = isSystemInDarkTheme())` via `App.kt:37` (referenced by DSM-001), so inheritance works automatically.

### 5.2 FoldioTheme.kt — delete `AuthTheme` composable (HIGH, paired with 5.1)

Must land in the same commit as 5.1 — see reasoning above. Also requires removing the KDoc references to `FoldioNearBlack` and `FoldioNearWhite` on `FoldioTheme.kt:51-52` since those constants are being deleted in 5.3.

### 5.3 FoldioColors.kt — delete the 6 auth-palette constants (HIGH)

Deleting `FoldioNearBlack`, `FoldioDarkCharcoal`, `FoldioElevatedCharcoal`, `FoldioSubtleDark`, `FoldioMutedGray`, `FoldioNearWhite` is a compile-time breaking change. Every file in § 3.3-3.10 that still imports these constants will fail to compile until they are migrated. This forces the migration to land atomically — you cannot accidentally ship a half-migration. Treat this as the "pressure test" step.

Risk mitigation: land this change **after** the leaf component + screen files are migrated. Sequence: 3.3 → 3.4 → 3.5 → 3.6-3.10 → then 3.2 (delete constants) → then 3.1 (delete `AuthTheme`) → 3.11 (unwrap nav graph). Or bundle everything into one commit — also acceptable for a ~10-file migration.

### 5.4 FoldioTextFields.kt (MEDIUM-HIGH)

The single largest file by number of changed lines (14 color references + 4 imports + 2 KDoc blocks). The `TextFieldDefaults.colors(...)` block at lines 146-165 has 10 of those 14 site changes concentrated into one call. Easy to miss one. Recommend a dedicated commit for this file.

Risk mitigation:
- Post-change grep: `rg '(FoldioDarkCharcoal|FoldioSubtleDark|FoldioMutedGray|FoldioNearWhite)' FoldioTextFields.kt` must return zero matches.
- Visual check the Login text field in both modes: focused state (border → primary), error state (border → error), default (border → outline), filled bg tint (light = white, dark = #1A1A1F).

### 5.5 FoldioSegmentedToggle.kt (MEDIUM)

4 color references. Smaller than 5.4 but on the critical path for Login and Register headers.

### 5.6 OnboardingScreen.kt, ForgotPasswordScreen.kt, ResetPasswordScreen.kt, RegisterScreen.kt, LoginScreen.kt (LOW per file)

Each is a 1-3 site migration. Independent, can land in any order relative to each other.

### 5.7 OnboardingIllustrations.kt (LOWEST — no behavior change)

Introduces a file-private palette and renames references — visually identical to pre-change. Safe to land last.

### Escalation items (none)

No gaps requiring a `DEV-NNN`. Every `WRONG` binding in the audit has a concrete migration target. The Onboarding illustrations are deliberately NOT theme-adapted per Decision 3, which is a deliberate design call (matches Figma's raster image fills) — not a deviation.

## 6. Phase 3 agent scope

- **Primary agent:** `presentation-dev` (solo, via TeamCreate workaround — Phase 3 for a DS migration on the auth flow is entirely inside `auth/presentation/`, `core/designsystem/`, and `navigation/`; no domain/data/DI/platform work).
- **`shared-dev` status:** IDLE — no domain, data, repository, or `core/domain` changes. No `expect/actual` declarations touched.
- **`android-dev` status:** IDLE — no drawable deltas (see DSM-001 § 5 which verified zero Android resources; DSM-002 does not introduce any). If `presentation-dev` hits an Android-specific rendering issue (unlikely — pure Compose), escalate.
- **`ios-dev` status:** IDLE — no iOS-specific changes. `OnboardingIllustrations.kt` lives in `commonMain` and uses platform-agnostic `Canvas` drawing; no platform vector drawables needed. If the iOS build fails, it's a symptom of the 5.1/5.2 structural change, not a platform-specific bug.

**Files in scope (exhaustive — 10 files):**

1. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioTheme.kt`
2. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt`
3. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioSegmentedToggle.kt`
4. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioTextFields.kt`
5. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/onboarding/OnboardingScreen.kt`
6. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/onboarding/OnboardingIllustrations.kt`
7. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/login/LoginScreen.kt` (optional hygiene — see § 3.7)
8. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/register/RegisterScreen.kt` (optional hygiene — see § 3.8)
9. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/passwordreset/ForgotPasswordScreen.kt`
10. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/passwordreset/ResetPasswordScreen.kt`
11. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/navigation/AuthNavGraph.kt`

That's actually 11 files if both optional hygiene files are included, or 9 if the two `FoldioAccent → tertiary` optional changes are deferred. Both optional files should be included because they're trivial and they close the file fully.

**Files explicitly OFF-LIMITS:**

- Any `commonTest/`, `androidUnitTest/`, `iosTest/` file (tests are locked baseline per hard rule 11, and § 4 confirms zero test references to the auth palette or `AuthTheme`)
- `FoldioShapes.kt`, `FoldioSpacing.kt`, `FoldioTypography.kt` — pure dp/sp/font tokens, no color concerns
- `FoldioDarkColorScheme` block in `FoldioColors.kt` lines 102-127 (dark mode must stay byte-identical)
- `FoldioLightColorScheme` block in `FoldioColors.kt` lines 74-100 (DSM-001 already finished the light-scheme contrast work; do not touch)
- `FoldioExtendedColors` data class and the `LightExtendedColors` / `DarkExtendedColors` instances at `FoldioColors.kt:131-165` (unrelated to auth migration)
- `FoldioButtons.kt`, `FoldioInlineErrorBanner.kt`, `FoldioPasswordRulesChecklist.kt` — DSM-001 already migrated all three (confirmed via file read on 2026-04-11). Do not re-touch.
- Any `domain/`, `data/`, `database/`, `di/` layer file
- Any `androidMain/`, `iosMain/` file
- `androidApp/src/main/res/values/themes.xml` (DSM-001 § 5 confirmed no palette hex values — leave alone)
- DSM-001's 7 already-touched files UNLESS this migration requires re-touching them. The only overlap is `FoldioColors.kt` (both DSMs must edit it, but different sections — DSM-001 touched the light scheme and container constants, DSM-002 deletes the auth-palette block).
- Any spec document in `docs/spec-sections/` — specs define the WHAT, DSM defines the HOW
- Any new `docs/deviations/*.md` file — no deviations per hard rule 9

## 7. Acceptance preview

Phase 7 acceptance-verifier should confirm:

1. **`AuthTheme` composable deleted.** `FoldioTheme.kt:60-62` contains only the `FoldioTheme` composable; no `AuthTheme` function exists. Grep `fun AuthTheme` in `composeApp/src/commonMain` returns zero matches.
2. **No `AuthTheme { ... }` call sites remain.** Grep `AuthTheme ` across `composeApp/src/commonMain` returns zero matches (the trailing space is significant — it's a function invocation, not a KDoc mention which would have `[` or `.`).
3. **6 auth-palette constants deleted.** `FoldioColors.kt` does not define `FoldioNearBlack`, `FoldioDarkCharcoal`, `FoldioElevatedCharcoal`, `FoldioSubtleDark`, `FoldioMutedGray`, `FoldioNearWhite`. Grep the full set across `composeApp/src/commonMain` returns zero matches (including import statements and KDoc references).
4. **`OnboardingIllustrations.kt` uses file-private palette.** File contains the 5 new `private val Illustration*` constants and the hand-coded drawings reference them — not any deleted auth constants. The file still compiles and renders identically to pre-migration (visual check via local build).
5. **DS component bindings migrated.**
   - `FoldioSegmentedToggle.kt`: container bg uses `MaterialTheme.colorScheme.surface`; active tab uses `surfaceVariant`; active label uses `onSurface`; inactive label uses `onSurfaceVariant`. Auth-only KDoc removed.
   - `FoldioTextFields.kt`: label, placeholder, leading icon, visibility icon all use `onSurfaceVariant`; field bg uses `surface`; default border uses `outline`; text colors (`focused/unfocused/disabled/error`) all use `onSurface`. Auth-only KDoc removed.
6. **Auth screen bindings migrated.**
   - `OnboardingScreen.kt:144, :198` use `onSurfaceVariant`. `:247` inactive dot uses `outline`.
   - `ForgotPasswordScreen.kt:125` back arrow uses `onSurface`. `:175, :272` subtitles use `onSurfaceVariant`.
   - `ResetPasswordScreen.kt:109` back arrow uses `onSurface`. `:132` subtitle uses `onSurfaceVariant`. `:238` unchanged (DSM-001 already migrated).
   - `LoginScreen.kt:125` folder tint uses `tertiary` (if optional hygiene applied).
   - `RegisterScreen.kt:114` folder tint uses `tertiary` (if optional hygiene applied).
7. **DSM-001 scope untouched.** `FoldioColors.kt:74-100` (light scheme), `FoldioColors.kt:102-127` (dark scheme), `FoldioButtons.kt`, `FoldioInlineErrorBanner.kt`, `FoldioPasswordRulesChecklist.kt`, and `FoldioColors.kt` extended colors block all byte-identical before/after Phase 3 (diff against the branch point of `feature/ds-migration-auth-light-theme`).
8. **Test suite unchanged.** `./gradlew :composeApp:allTests` passes without any test file modifications.
9. **No new DEV-NNN.** `docs/deviations/wave-1-auth-deviations.md` byte-identical before/after Phase 3. No new deviation files created.
10. **Build passes cleanly.** `./gradlew :composeApp:assembleDebug` passes. The 6 auth-palette constant deletions in `FoldioColors.kt` will surface any missed reference at compile time — this is the pressure-test acceptance gate.

### Known limitation — runtime visual verification gap

Phase 7 acceptance-verifier cannot currently generate runtime screenshots of Compose UI in the automated pipeline. Visual proof for DSM-002 relies on:

- **Figma cross-reference:** Phase 7 can open each of the `docs/design-cache/light-theme.md` deep links (`309:2` for the light auth mirror, `1:705` for the dark source) and compare against the running app locally.
- **Static binding verification:** The 10 checkpoints above are all static grep-based verifications against the source tree. They provide strong evidence the migration is structurally complete, but they do not prove pixels match.
- **Manual visual spot-check:** A human reviewer must build the app in both light and dark mode, navigate through Onboarding → Login → Register → Forgot Password → Reset Password, and verify each screen's colors match the Figma mirror. This is a one-person, ~5-minute check but it is not automatable in the current pipeline.

**Verification gaps caused by the runtime-screenshot limitation:**
- Alpha values and opacity layering (e.g., `error.copy(alpha = 0.10f)` in the inline banner) cannot be verified programmatically.
- `TextFieldDefaults.colors(...)` compositing on a filled `surface` background is behavior-dependent; static checks catch the token but not the visual result.
- The `OnboardingIllustrations.kt` Canvas rendering on a light background (new context after `AuthTheme` removal) cannot be verified without rendering.
- `FoldioSegmentedToggle` active-tab contrast in light mode (`onSurface` #0F0F11 on `surfaceVariant` #F0F0F5 = 18.1:1 per `docs/design-cache/light-theme.md:134`) is calculated from DSM-001's verified ratios, but rendering could differ if the component's padding interacts unexpectedly.

This limitation is documented because Task #17 (proposed screenshot-capture skill, referenced in this audit's instructions) is not yet shipped. DSM-002 is the first DS migration to surface the gap explicitly; future DS migrations should assume the same constraint until Task #17 lands.

## 8. Lessons from DSM-001

DSM-001's Phase 1 produced a comprehensive audit (318 lines, 9 sections) but made one load-bearing structural error: it deferred the entire auth flow as `SPECIAL_CASE` based on a single KDoc comment in `FoldioTheme.kt:49-57`, without cross-referencing `docs/design-cache/light-theme.md:16` which explicitly inventories `309:2` as the light auth mirror. The KDoc was a wave-1 artifact (written months before the light-theme mirror existed); the design cache was updated on 2026-04-10 and was the correct source of truth. This is an example of **code comments out of sync with design decisions** — a very common failure mode for documentation, made worse here because the Phase 1 auditor trusted the in-source comment over the design artifact.

**Process change for DSM-002's Phase 1:** I explicitly read `docs/design-cache/light-theme.md` § "Light pages created" BEFORE reading any KDoc comment in `core/designsystem/`, and I treated the design cache as the authoritative source of truth with Figma MCP as the tie-breaker when the cache was ambiguous. I also spot-checked the actual Figma variable bindings via `mcp__figma__use_figma` for 7 specific screens (Sign In, Sign In Error, Create Account, Create Account Error, Reset Password, Check Email, Passphrase Setup) before proposing any migration target, so every token choice in § 2 traces to a concrete Figma node ID with its variable binding captured live. **Rule for future DS migrations: in-source KDoc about design intent is a hint, the Figma variable binding is the ground truth.** When they disagree, update the KDoc.
