---
name: Design System Figma-Verified Deviations
description: Major deviations between Figma designs and code; color palette completely wrong, typography mismatched, button shape wrong
type: project
---

Figma-verified deviations found on 2026-04-09 (supersedes prior skill-pattern comparison):

**CRITICAL -- Color Palette Completely Wrong:**
- Primary: Figma `#4F8EF7` vs Code `#2563EB`/`#60A5FA`
- Error: Figma `#F24D4D` vs Code `#DC2626`/`#F87171`
- Background (dark): Figma `#0F0F11` vs Code `#0F172A`
- Surface (dark): Figma `#1A1A1F` vs Code `#1E293B`
- Code uses Tailwind Slate palette; Figma uses custom charcoal palette

**CRITICAL -- Missing Extended Colors:**
- Success (`#23C55E`), Warning (`#F5A623`), Offline (`#6B7280`) -- all in Figma, none in code

**HIGH -- Typography:**
- Figma requires Inter font family (ExtraBold 800 for titles); code uses platform default
- Figma requires JetBrains Mono for filenames/paths/metadata; not in code
- Type scale sizes differ (Figma: 32,26,24,20,17,15,14,13,12,10 vs M3 standard scale)

**HIGH -- Button Shape:**
- Figma: 12dp corner radius; Code: M3 default 20dp fully rounded

**MEDIUM -- Spacing gaps:** Figma has 12dp, 48dp, 64dp; code skips these

**MEDIUM -- Missing components:** ConfirmationDialog, FAB, BottomSheet, BottomNav, TertiaryButton

**Why:** The design system was coded from skill pattern examples without Figma verification. Now that MCP is connected, the true Figma specs reveal substantial differences.

**How to apply:** P0 color fix is blocking -- must be resolved before any feature screens are coded, or every screen will need color rework later.
