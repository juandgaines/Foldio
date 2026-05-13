---
name: w45-home-quick-actions-verdict
description: W4.5 Home fix-loop-1 per-frame audit (2026-05-13). Verdict C — QuickActionsRow does NOT exist in any Figma phone-portrait frame; Phase 0c cache fabricated it from overview-PNG-only inference.
metadata:
  type: project
---

W4.5 Home fix-loop-1 per-frame designer audit completed 2026-05-13 on `feature/w4.5-home`.

**Verdict: C — REMOVE QuickActionsRow.** The 3-button Upload / Camera / New folder cluster is absent from all ~6 populated phone-portrait Home mocks in Figma section `755:3`. Phase 0c cache (2026-05-12) fabricated the composition from overview-PNG-only inference; `home-recon.md` line 41 explicitly noted the Figma node ID was "unknown precise ID — must be probed in Phase 0c" but the probe never happened.

**Other findings:**
- **Top-bar inset:** Figma draws the brand top bar BELOW the system status bar (~24-30 px gutter in 376×3200 overview, ~12-15 dp at 360dp logical). HomeScreen must apply `WindowInsets.statusBars` padding.
- **Offline banner color:** Figma `FoldioInlineCard` DS at `813:293` exposes 3 kinds only: Warning (`#f5a623` orange), Info (`#4f8ef7` blue), Error (`#f24d4d` red). NO gray-blue offline variant. Code's `extended.offline = #6B7280` is **code-invented, unbacked by Figma DS**. Offline banner should route through `InlineCard kind=Info` (blue), not a custom gray-blue token. The token itself needs a follow-up DSM ticket — recommend removing or remapping.

**MCP enumeration was BLOCKED:** `get_metadata` and `get_design_context` on `755:3` both returned 76K+ chars (above 25K-token tool-output cap). Sequential probing across 20+ candidate node IDs in `755:*`, `756:*`, `2232:*`, `2235:*`, `2240:*` yielded only individual DS storage-card-variant frames (e.g. `2232:13967`, `932:300`), never full Home phone-frames. Per-frame node IDs remain unresolved.

**Per-frame PNGs NOT on disk:** subagent has no Bash/curl tool. Short-lived URLs documented in `home.md` § Per-frame correction must be downloaded by a shell-capable helper before they expire.

**Impact on W4.5 presentation-dev (sub-task-2):** delete `QuickActionsRow.kt` and its invocation in `HomeScreen.kt`; replace with a 14dp `Spacer`. Delete `home_quick_action_*` strings. Apply `WindowInsets.statusBars` padding to scaffold. Switch offline banner to `InlineCard kind=Info` (blue) — leave `extended.offline` token unchanged for non-banner surfaces (sync pill, storage card offline tint) and file a follow-up DSM ticket.

**Home semantics shift:** Home becomes a **read-only dashboard** (top bar + storage card + breakdown card + Recent list). All write operations (Upload / Camera / New folder) live on the Files tab FAB / overflow.

Cross-references: see [[home_phase_0c_cache]] for the prior over-broad cache; [[2026_05_07_cache_regen]] for the original cache-regen blockers; [[section_metadata_too_large]] for the documented escape hatch this audit hit; [[no_shell_curl_blocker]] for the per-frame PNG limitation.
