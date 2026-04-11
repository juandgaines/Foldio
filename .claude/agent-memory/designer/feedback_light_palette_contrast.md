---
name: Light palette contrast failures in code lightScheme
description: FoldioLightColorScheme has two WCAG AA fails that are fixed in Figma but NOT in code; surface as proposal when touching FoldioColors.kt
type: feedback
---

The `FoldioLightColorScheme` in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt` has two WCAG AA contrast failures that impact legibility on real screens:

| Component | Pair | Code value | Ratio | Result |
|---|---|---|---:|:---|
| Filled text-field placeholder | `onSurfaceVariant` on `surfaceVariant` | `#6B6B7A` on `#F0F0F5` | 4.21:1 | FAIL (need ≥4.5:1) |
| Dialog confirm button label / primary-filled button label | white on `primary` | `#FFFFFF` on `#4F8EF7` | 3.29:1 | FAIL (need ≥4.5:1) |

**These failures were fixed in the Figma variable collection only** (2026-04-10 light-theme pass), not in code:
- Figma `onSurfaceVariant` Light: `#5A5A68` → ~5.34:1 PASS
- Figma `onPrimary` Light: `#0F0F11` → ~6.45:1 PASS (dark-on-blue, not white-on-blue)

**Why:** The user explicitly said "don't silently change the palette" when the designer updated Figma. The contrast fixes were confined to the design file so code can be updated separately (with a review) if desired.

**How to apply:** When editing `FoldioColors.kt`, consider proposing these two code changes to match Figma. Both are light-mode-only (dark theme values unchanged). Exact diff:

```kotlin
private val OnSurfaceVariantLight = Color(0xFF5A5A68)   // was 0xFF6B6B7A

val FoldioLightColorScheme = lightColorScheme(
    primary = FoldioPrimary,
    onPrimary = Color(0xFF0F0F11),                      // was Color.White
    // ... rest unchanged
)
```

Do NOT apply without user approval. Surface as a suggestion.

**Do not re-measure or re-fail the same pairs** — the Figma fix is already documented in `docs/design-cache/light-theme.md` and is the verified ground-truth contrast audit. Trust that file.
