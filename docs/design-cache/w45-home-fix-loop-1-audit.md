# W4.5 Home Fix-loop-1 — Designer Audit

**HEAD audited:** `606ec3d` on `feature/w4.5-home`
**Date:** 2026-05-13
**Auditor:** designer agent

## Status: APPROVED WITH NOTES
## MCP screenshot fetch: not retried (prior session hit output-cap on `755:3` enumeration — see [[section_metadata_too_large]]); audit relies on on-disk Figma overview PNGs in `docs/design-cache/home-screenshots/` + the rendered goldens themselves + direct code reads of `HomeScreen.kt`, `FoldioBrandTopBar.kt`, `FoldioInlineCard.kt`.

## Per-golden audit

| # | Golden | QuickActionsRow gone | Status-bar gutter | Offline=Warning (if applicable) |
|---|---|---|---|---|
| 1 | HomePhonePortraitDefaultDarkPreview | ✅ | n/a (preview spec has 0 status-bar inset) | n/a |
| 2 | HomePhonePortraitEmptyDarkPreview | ✅ | n/a (preview spec) | n/a |
| 3 | HomePhonePortraitOfflineDarkPreview | ✅ | n/a (preview spec) | ✅ (orange warning, Icons.Default.Warning, ~`#f5a623` tint) |
| 4 | HomePhonePortraitSyncErrorDarkPreview | ✅ | n/a (preview spec) | n/a (error banner = red, correct) |
| 5 | HomePhonePortraitStorageCriticalDarkPreview | ✅ | n/a (preview spec) | n/a (storage banner = orange warning, correct) |
| 6 | HomeTabletPortraitDefaultDarkPreview | ✅ | n/a (preview spec) | n/a |
| 7 | HomeTabletLandscapeDefaultDarkPreview | ✅ | n/a (preview spec) | n/a |

## Cross-checks

- **14dp spacer replacing QuickActionsRow renders cleanly:** ✅
  - Verified visually in all 7 goldens — storage breakdown card flows directly into "RECENT" header with a small (14dp) gap. No 3-button row anywhere.
  - Verified in source: `HomeScreen.kt:202` — `Spacer(modifier = Modifier.height(14.dp))` with explanatory comment.
  - `Grep` for `QuickActionsRow` / `home_quick_action` finds zero hits in production source; only present in `.claude/agent-memory/**` and `docs/**` (historical context).

- **Gutter height visually proportional to a real status-bar (~24dp):** ⚠️ Cannot be verified in goldens.
  - **Why:** `@Preview(device = "spec:width=360dp,height=800dp")` does not synthesize system status-bar insets in screenshot tests — `WindowInsets.statusBars` is empty in the test harness, so the rendered golden shows the brand top-bar starting at y=0. This is **expected** Compose-screenshot behavior.
  - **Code verified:** `FoldioBrandTopBar.kt:47` applies `.windowInsetsPadding(WindowInsets.statusBars)`. `FoldioScaffold.kt:36` sets `contentWindowInsets = WindowInsets.safeDrawing`. At runtime on a real device, both the status-bar gutter and the safe-drawing padding will be honored.
  - **Recommendation:** confirm the gutter via a one-off `android screen capture` against a debug install before declaring this fix runtime-correct. The golden alone does not prove it.

- **Warning orange matches Figma's InlineCard warning kind:** ✅
  - `FoldioInlineCard.kt:58` maps `WARNING → MaterialTheme.colorScheme.extended.warning`. Rendered offline banner shows the warning triangle (`Icons.Default.Warning`) + orange text + orange-tinted border + low-alpha orange background. Matches Figma DS `813:293` warning variant tint per my 2026-05-13 prior verdict.
  - `HomeScreen.kt:150` correctly routes offline → `InlineCardKind.WARNING` (not `INFO`, not a custom offline kind). Matches the user's call on this fix-loop.

## Notes / risks

1. **String-resource escape bug (NEW, not in scope of this fix-loop but visible in 2 goldens):**
   - The offline-banner golden renders `You\'re offline — viewing cached files.` and the sync-error golden renders `Couldn\'t sync. Tap to retry.` — the backslash from XML-apostrophe escaping is leaking into rendered text.
   - Source: `strings.xml:379` (`Couldn\'t`) and `strings.xml:381` (`You\'re`).
   - **Root cause:** Compose Multiplatform's resource loader does not unescape `\'` the way the Android resources framework does for Android-native XML strings. Use a literal apostrophe in the XML for Compose Resources string files, no escaping required.
   - **Recommendation:** file as a separate copy-bug ticket. Do NOT block fix-loop-1 on this — it's pre-existing and orthogonal to the three fixes under audit. Same issue likely affects every CMR string with `\'`.

2. **Tablet-landscape composition:** golden #7 renders the two-pane layout (Storage card + breakdown on left, Recent list on right) per `home-figma-responsive.md`. No QuickActionsRow appears in either pane. Looks correct.

3. **Tablet-portrait composition:** golden #6 renders single-pane with breakdown card promoted to TABLET layout (Documents/Archives un-truncated, version-history row preserved). Matches `home-figma-responsive.md` § Tablet portrait.

4. **Status-bar inset verification gap:** the audit gate this team has historically relied on (screenshot goldens) is **structurally blind** to system-inset behavior. Future Home/topbar fixes that touch inset chains should be verified via `android screen capture` on a real emulator before audit sign-off. Flagging for future pipeline discipline; not a blocker here.

## Verdict

**APPROVED WITH NOTES.**

All three target fixes land correctly in source and (where verifiable) in the rendered goldens:
- Fix 1 (QuickActionsRow removed): ✅ visually and in source.
- Fix 2 (status-bar inset applied): ✅ in source; not verifiable in goldens by design — recommend runtime check before merge.
- Fix 3 (offline = Warning orange): ✅ visually and in source.

No MUST-FIX items. Two notes:
- **NOTE-1 (non-blocking, separate ticket):** `\'` escape sequences are leaking into rendered text in 2 banner strings. Unrelated to fix-loop-1.
- **NOTE-2 (non-blocking, process):** run `android screen capture` on a debuggable install of HEAD `606ec3d` before merging to main, to confirm the status-bar gutter renders on a real device (the goldens cannot prove it).
