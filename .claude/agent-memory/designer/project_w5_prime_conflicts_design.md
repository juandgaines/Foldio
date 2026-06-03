---
name: project-w5-prime-conflicts-design
description: 2026-06-02 W5' Conflict-resolution dialog design cache notes — what FoldioDialog can't render and what reskins FoldioVersionCell needs
metadata:
  type: project
---

W5' Conflict-resolution dialogs design cache at `docs/design-cache/w5-prime-conflicts.md` (authored 2026-06-02 against Figma `1475:8487` D1 + D2 dialogs, plus `1578:8774` edge-cases page and `1582:9357` inline-card row).

**Two key findings the presentation-dev needs:**

1. **`FoldioDialog` cannot render the W5' dialogs as-is.** The existing `RESOLVE_EDIT_EDIT` / `RESOLVE_DELETED_ELSEWHERE` enum stubs in `FoldioDialog.kt:46-48` route to the WARNING icon-plate + centred title + fixed 141.dp two-button row. The W5' dialogs have **no icon plate**, **left-aligned title with × close**, **3-button row** (D1) or 2-button (D2) each with `flex-1` distribution. Recommendation in §8: build `ConflictResolutionDialog` directly on `BasicAlertDialog` + `Surface`, not via `FoldioDialog`. The stub kinds can be deleted (no useful rendering logic) or left for source-compat.

2. **`FoldioVersionCell` exists but needs a reskin** before W5' can use it. Currently hard-coded `.size(140.dp, 94.dp)` (matches Figma showcase `1535:8723` standalone); W5' dialogs need fluid-width `flex-[1_0_0]`. Required changes: (a) remove `.size()` constraint → accept `Modifier.weight(1f)`; (b) add `VersionCellKind.YOURS_LOCAL` enum value for D2's "YOUR LOCAL VERSION" copy; (c) selected border 1.5dp → 1.0dp to match Figma; (d) nullable `onClick` (D2 cell is non-interactive).

**Other facts captured:**

- D1 dialog is **340×256 dp**, D2 is **340×272 dp**, both at 20.dp internal padding (`FoldioDialog` uses 24.dp — minor drift).
- All three D1 buttons are equal-width `flex-1` with order **Keep Mine | Keep Both | Use Server (primary)**. D2 is **Discard | Save as new (primary)**.
- **NO red Discard.** Figma renders Discard as a neutral secondary outlined button, not destructive. Body subtitle carries the destructive weight ("Your local edits aren't saved").
- **Conflict row badge stays amber** (`extended.warning` / `#F5A623`). Confirmed zero drift from W5a-4 cache. Red (`colorScheme.error`) remains exclusive to Failed rows — the contrast is load-bearing.
- **No new full DS atoms.** Just 1 enum addition (`FoldioSnackbarKind.WARNING` — Figma `1556:8825` push-notification amber accents), 1 reskin (`FoldioVersionCell`), 1 optional `FoldioButtonSize.S = 36.dp` (or accept 48.dp drift), and ~15 new strings.
- **Push notifications (Figma row 4 of `1578:8774`) deferred** per user direction — filed in `docs/pending/figma-impl-gaps.md` as `conflict-push-notifications`. In-app `FoldioSnackbar(WARNING + Resolve action)` is the v1 surface.
- Variable defs returned `{}` for `1475:8487` — dialogs use raw hex literals (`#1E1E24`, `#4F8EF7`, etc.), not bound variables. All resolved to semantic tokens in the cache.
- Snackbar icon-family drift (`Material_Symbols_Outlined` vs `Icons.Filled`) is **DS-wide pre-existing, already tracked** in `r5-2a-pending-tasks.md`. Not W5' scope.
- JetBrains Mono not in theme — same precedent as [[project_file_versioning_design]]. Accept for v1 audit; theme-add is a separate task.
