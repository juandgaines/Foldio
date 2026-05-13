---
name: project-home-phase-0c-cache
description: Phase 0c full Home design cache written 2026-05-12 on feature/home-design-cache; covers 7 states + 4 responsive variants; per-state PNGs pending shell follow-up
metadata:
  type: project
---

W4.5 Home **Phase 0c** complete on `feature/home-design-cache` branch 2026-05-12. Files written:

- `docs/design-cache/home.md` — full design cache with composition, data flow, string resources, interaction flows, component map, 7 per-state HomeScreen breakdowns (default, empty, sync error, storage critical, offline, tablet portrait, tablet landscape).
- `docs/design-cache/home-figma-responsive.md` — FIX-LOOP-3 #1 deliverable, 4 responsive variants (phone portrait / tablet portrait / tablet landscape / phone landscape) with golden checklist (7+1 PNGs).

**Open-item resolutions:**
1. **Quick actions row** = screen-level composition at `composeApp/.../home/presentation/components/QuickActionsRow.kt` (NOT a DS atom). 3 buttons (Upload / Camera / New folder) — each `Modifier.weight(1f)` inside `Row(spacedBy(8.dp))`, container `extended.surfaceElevated` + 1dp `extended.outlineSubtle` border, 14dp radius, ~64dp tall.
2. **Live activity tile** = NOT a dedicated tile. Collapses into existing components: `FoldioSyncStatusPill` in top-bar trailing slot + `FoldioOperationsPill` conditionally rendered between breakdown and Recent header when `activeOperationsCount > 0`.
3. **Bottom-nav Home icon** = `Icons.Default.Home`. Add as new first-position item; final order Home/Files/Recents/Settings (4 tabs).
4. **Tablet landscape** = two-pane split (left 488dp: storage card + breakdown + quick actions; right weighted: Recent header + LazyColumn). Top bar + bottom bar span full width.

**MCP availability blockers:**
- `get_screenshot` returned short-lived URLs (2 captured at 2048px and 3200px max-edge) but agent has no shell to curl them onto disk. URLs are recorded in `home.md` § Provenance with download instructions for a shell-capable helper.
- `get_metadata` and `get_design_context` on section 755:3 both exceed 25K-token Read cap (77K-char output). Per-state phone-frame node IDs NOT enumerated. Documented as non-blocking for W4.5 dev start; becomes blocking at Phase 6 visual audit unless a UI-driven node-id drop happens first.

**W4.5 dev start status:** UNBLOCKED. The cache is complete enough for presentation-dev to build the screen against existing DS atoms. The pending per-state PNGs only block Phase 6 visual audit.

**New strings needed (W4.5 will add):** `home_quick_action_upload`, `_camera`, `_new_folder`, `_offline_toast`, `home_recent_section_title`, `home_recent_see_all`, `home_sync_error_banner`, `home_storage_critical_banner`, `home_offline_banner`, `home_empty_title`, `home_empty_subtitle`, `home_tab_label`, `home_brand_avatar_a11y`.

**No new DS atoms required** — everything Home needs is shipped (PRs #60 storage card + #61 breakdown card + the existing 12-component DS inventory).

Related: [[project_home_recon_2026_05_12]], [[feedback_section_metadata_too_large]], [[feedback_no_shell_curl_blocker]], [[feedback_root_column_not_scaffold]], [[feedback_dark_only_this_iteration]].
