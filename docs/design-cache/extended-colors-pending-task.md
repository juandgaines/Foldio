# Extended Colors — Light/Dark Variants Pending Task

## Status: BLOCKED (Needs Designer Input)
## Created: 2026-04-09
## Figma Location: Color System node `5:15` in file `p3GmbWG5ZFgHFM4BzXHzCw`

> **Note (2026-05-11):** Dark-only this iteration — see auto-memory `feedback_dark_only_this_iteration.md`. Light variants are NOT blocking R3+. Keep this task open for when light theme returns.

> **Update (2026-06-15, #307):** Partial light-mode unblock. `LightExtendedColors` previously reused the **dark** `surfaceElevated` (`#151518`) and `outlineSubtle` (`#2A2A30`), so in light mode the storage card, storage-breakdown card, and Home empty-state cards painted a near-black fill under dark `onSurface` text → **illegible (dark-on-dark)**. #307 split these into real light values: `surfaceElevated = #FFFFFF` (white card on the `#F8F8FA` page) + `outlineSubtle = #E4E4EA` (hairline); dark keeps its values via renamed `*Dark` constants. **Still pending designer:** Figma-confirmed light values for these two **and** the rest of the dark-only extended tokens (`fileKind*`, plus the `success`/`warning`/`offline` below). Tracked on the Home side as item 10 in `home-figma-pending-tasks.md`.

---

## Problem

The `FoldioExtendedColors` currently use the same values in both light and dark themes:

| Token | Current Value | Used For |
|-------|--------------|----------|
| Success | `#23C55E` | Passed rules, confirmations |
| Warning | `#F5A623` | Warnings, caution states |
| Offline | `#6B7280` | Offline indicators |

M3 core colors (primary, error, etc.) already adapt between light/dark via two separate color schemes. Extended semantic colors should do the same for visual consistency and contrast compliance.

---

## What the Designer Needs to Provide

Dark-adapted variants for all three extended colors. Specifically:

1. **Success (dark)** — a variant of `#23C55E` that works on dark backgrounds (may need slight desaturation or brightness adjustment)
2. **Warning (dark)** — a variant of `#F5A623` for dark backgrounds
3. **Offline (dark)** — a variant of `#6B7280` for dark backgrounds
4. **Success (light)** — a variant for light backgrounds (current value may be fine, or may need contrast adjustment)
5. **Warning (light)** — same consideration
6. **Offline (light)** — same consideration

---

## How to Apply (Once Values Are Provided)

Update `FoldioColors.kt`:
1. Define separate `FoldioExtendedColors` instances for light and dark
2. Select the correct one in `FoldioTheme` based on `darkTheme` parameter
3. Pattern: `ColorScheme.extended` extension property (already in place)

---

## References

- Code: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/FoldioColors.kt`
- Pattern decision: Use `ColorScheme` extension, not custom theme object (`@Immutable data class`)
- Figma file: `p3GmbWG5ZFgHFM4BzXHzCw`, Color System node `5:15`
