---
name: settings-storage-redesign
description: 2026-06-16 Settings/Storage/Offline/Change-Password redesign — new Figma nodes 1658:*/2730:* supersede old settings.md (1597:9656); design caches written
metadata:
  type: project
---

2026-06-16 Settings/Storage/Offline/Change-Password redesign. Authored 4 design caches from team-lead Figma captures (designer had no Figma MCP — see [[feedback_figma_mcp_tools_can_be_unregistered]]; artifacts staged in `docs/design-cache/figma-raw/` + `screenshots/`).

**New section nodes (supersede old `settings.md` root 1597:9656):**
- Settings portrait `1658:10423`, landscape 2-col `1658:10551`, clear-cache row `1658:10511`
- Device storage card `2730:14321`
- Offline list `1650:10329`
- Change password form `1614:9737`, save-error banner `1667:10504`, success `1642:10311`

**Files written:** settings-redesign.md, device-storage-card.md, offline-list-version.md, change-password-redesign.md.

**Key design facts:**
- Settings = grouped rounded cards (radius 14, bg `surface #1a1a1f`), rows FLUSH (NO dividers in Figma). Sign-out is INSIDE the Account card (not red, not bottom).
- Storage segmented bar: Other apps `#64748b`=`extended.fileKindVersionHistory`, Foldio `#4f8ef7`=primary, Foldio cache `#f5a623`=`extended.warning`, Free=bare track `#2a2a32`. All 3 filled segments map EXACTLY to existing tokens — NO new bar tokens. Only the Free legend dot `#5b5b66` is genuinely new.
- Offline list = single-field delta on file-list-item v2: meta becomes "{size} · v{N} · Available offline"; keep "Older version" stale chip (#163).
- Change-password: 4 Figma rules but MUST reconcile vs AuthValidator canonical set (FLAG-4); reuses FoldioInlineErrorBanner (top save-error) + FoldioSnackbar success "Master password changed"; remove Stage.Pending + passphrase dialog.

**Open items raised to team-lead:**
- (a) portrait Sync card OMITS Background sync; landscape includes it — recommend both (wire to SyncPreferences.autoRefreshOffline).
- (b) NEW greys w/o tokens: page bg `#0a0a0c` (vs `#0F0F11`), `#6b6b75`/`#a8a8b3`/`#e9e9ee` (settings rows), `#5b5b66` (Free dot). Designer decision: adopt onSurfaceVariant/outline w/ MINOR drift OR add extended tokens. Don't hardcode.
- Extended tokens (warning, fileKindVersionHistory, outlineSubtle) are dark-only; light values still pending per existing extended-colors-pending-task.md.
