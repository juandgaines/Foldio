# W5a-1 Sync Shell — Visual Audit (Phase 6)

> Audited: 2026-05-25
> Scope: W5a-1 Sync tab **shell only** — header/status, connectivity banners, scope chips, empty states.
> OUT OF SCOPE (intentionally empty this PR, not flagged): transfers feed, failed/recent lists, conflict-resolution dialog.
> Figma source of truth: design cache `docs/design-cache/sync.md` + cached screenshots in `docs/design-cache/sync-screenshots/` (node `1444:8111`, confirmed FRESH today).
> Implementation goldens: `androidApp/src/screenshotTestDebug/reference/.../SyncScreenshotsKt/*.png`
> Implementation source: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt`
>
> Confidence: REDUCED — compared rendered Compose goldens vs cached Figma PNGs by eye. No live device `android layout` tree, no `diff_pngs.py` montages (goldens are static previews, not a running app). Structural deltas below are visual, not tree-diffed.

---

## RE-AUDIT (2026-05-25, fix loop) — VERDICT: PASS for W5a-1 shell

Re-read all six regenerated goldens fresh on current HEAD:
- **F1 RESOLVED** — no literal backslash anywhere. All states render "Everything is up to date".
- **F2 RESOLVED** — header is now a "Sync"-titled browse bar (large "Sync" left, colored status pill + label top-right: green "Up to date", red "Sync failed"/"Offline", amber "Waiting for Wi-Fi"). The "Foldio" brand bar + "?" button are gone. Matches Figma phone-E/B/C presentation.
- **F3 RESOLVED** — all-synced copy realigned to "Everything is up to date" + subtitle "Your files are synced across all your devices." Matches Figma intent.
- **F4** — deferred (surfaceVariant card), not re-flagged per team-lead.

### Assessed: degraded-status + "Everything is up to date" body co-render — NON-BLOCKING for W5a-1
The Error golden (and equally the Offline + Paused goldens) shows a degraded status pill/banner at the top while the body reads "Everything is up to date." My read: this is a **shell artifact, not a blocking contradiction**, acceptable for W5a-1, because:
- W5a-1 ships the chrome only; content sections are *intentionally* empty this PR, so the empty-body fallback fires regardless of connectivity. The body answers "what is in your sync queue?" (nothing), while the banner answers "what is the connection doing?" (failed/offline/paused) — two different questions.
- It is not a *visual* defect (no overlap, no double-bar, correct tokens); it is a *semantic* placeholder that disappears the moment the transfers/queued/failed feeds land in a later PR.
- It does not violate a W5a-1 acceptance criterion — the shell ACs are about surfacing status + banners + chips + a non-blank body, all of which pass.

**Recommendation (non-blocking, for the follow-up PR that wires real feeds):** once the failed/queued lists exist, make the empty-body copy connectivity-aware so an OFFLINE/ERROR/PAUSED state with an empty queue does not assert "Everything is up to date" — e.g. suppress the success empty-state and show a neutral "Nothing to sync right now" when status != SYNCED. File as a W5a-2 follow-up, not a W5a-1 blocker. Owner: presentation-dev.

---

## Original audit (pre-fix) — 2 BLOCKING FAILs, 2 non-blocking FAILs

| # | Finding | Severity | Owner |
|---|---|---|---|
| F1 | Empty-state title renders literal backslash: `Everything\'s synced` | **BLOCKING** | presentation-dev |
| F2 | Wrong app bar — "Foldio" brand bar + "?" button instead of a "Sync"-titled bar | **BLOCKING** | presentation-dev |
| F3 | Empty-state copy mismatch: implementation "Everything's synced / Your files are up to date…" vs Figma "Everything is up to date" | non-blocking | presentation-dev |
| F4 | Empty state has no surface card; Figma wraps the all-synced empty state in a `surfaceVariant` rounded card | non-blocking | presentation-dev |

PASS items: status header presentation, all three connectivity banners, scope-chip set + selection styling, conflicts-filter empty copy, no double-scaffold/chrome bug.

---

## Side-by-side findings

### F1 — Literal backslash in "Everything's synced" — BLOCKING (confirmed)
- **Where:** every state that shows the all-synced empty body — Synced empty, Paused, Offline, Error goldens all render `Everything\'s synced`.
- **Root cause:** `composeApp/src/commonMain/composeResources/values/strings.xml:261`
  `<string name="sync_empty_synced_title">Everything\'s synced</string>`
  Compose Multiplatform string resources do **not** honour the Android XML `\'` apostrophe escape — the backslash is rendered literally. Plain `Everything's synced` works (no escaping needed in CMP resources; apostrophe is not a delimiter).
- **Fix:** change line 261 to `Everything's synced` (drop the `\`). Verify no other CMP string in this file uses `\'` — grep flagged only this one in the sync block, but a repo-wide `\\'` sweep is cheap insurance.
- **Owner:** presentation-dev.

### F2 — Wrong app bar (brand bar vs "Sync" title) — BLOCKING (confirmed)
- **Implementation:** `SyncScreen.kt:80-85` mounts `FoldioBrandTopBar(avatarInitial, onAvatarClick)`, which renders the purple folder glyph + "Foldio" wordmark on the left and a blue circular "?" button on the right. The goldens confirm this on all six screens.
- **Figma:** every Sync phone (E-idle, B-paused, C-offline) renders a plain large-title app bar titled **"Sync"** on the left, with the connection-pin dot at the **top-right** of the bar (the dot the design cache calls `connection-pin`). No brand wordmark, no "?" button.
- **Assessment:** this is a fidelity FAIL, not a justified deviation. The screen is the Sync tab detail surface; titling it "Foldio" with a help button is a different component than the design specifies. The status label ("Up to date" / "Waiting for Wi-Fi" / "Offline") currently lives in a separate row *below* the bar, whereas Figma folds the status into the connection-pin dot in the bar's top-right and uses the large title purely for "Sync".
- **Fix:** replace `FoldioBrandTopBar` with a Sync-titled top bar (large-title "Sync"); relocate the connection-pin to the bar's trailing slot to match Figma. Confirm whether a "Sync"-title DS top bar variant exists before inventing one — the DS section (`813:158`) is source of truth.
- **Owner:** presentation-dev. (If no DS top-bar "Sync title" variant exists, flag to designer for a DS addition before implementing — do not invent a one-off bar.)

### F3 — Empty-state copy mismatch — non-blocking
- **Implementation (idle/all-synced):** title "Everything's synced", subtitle "Your files are up to date across all devices." (`strings.xml:261-262`).
- **Figma (phone-E):** single line "Everything is up to date" inside the card — no separate subtitle.
- **Assessment:** the implementation copy is richer (title + subtitle) and arguably better UX, but it does not match the drawn Figma copy. Marking non-blocking because it does not violate a spec AC (the relevant ACs are about *surfacing* the synced state, not exact wording) and the spec-analyzer filter should confirm. Flagging for a copy-alignment decision rather than a hard fix.
- **Owner:** presentation-dev (pending copy decision from designer/PM).

### F4 — Empty state missing surface card — non-blocking
- **Implementation:** `FoldioEmptyState` renders a centered icon + title + subtitle directly on `colorScheme.background` (no container).
- **Figma (phone-E):** the all-synced empty state sits inside a rounded `surfaceVariant` card (~280dp wide, centered) with the green check-cloud illustration inside. The design cache variable-bindings table calls this out: "Empty-state illustration · `colorScheme.surfaceVariant` background".
- **Assessment:** visual structural delta. Non-blocking because `FoldioEmptyState` is the shared DS empty-state component — if its container treatment is wrong, that is a DS-level decision, not a Sync-screen bug. The Figma card framing may be a Figma-only flourish that the DS component deliberately drops. Flag for DS reconciliation, not a Sync-screen patch.
- **Owner:** presentation-dev / designer (DS-level — confirm `FoldioEmptyState` container treatment against DS node `813:324`).

---

## PASS detail

- **Status header presentation (`SyncStatusHeader`, SyncScreen.kt:128-175):** label + colored pin per state matches the design intent — green "Up to date", amber "Waiting for Wi-Fi", red "Offline", red "Sync failed". Colors use `extended.success` / `extended.warning` / `colorScheme.error` correctly. NOTE: Figma folds this into the top-right pin dot (see F2); the *content* is right, the *placement* is the F2 issue.
- **Connectivity banners (`SyncConnectivityBanner`, SyncScreen.kt:183-214):**
  - Paused → Warning `FoldioInlineCard` with amber border + warning triangle: matches Figma phone-B framing (Figma copy differs slightly — "Waiting for Wi-Fi · Sync paused while on mobile data" vs Figma "Syncing paused to conserve battery", but the W5a-1 wifi-only string is the intended one per spec). Mutually-exclusive banner logic correct.
  - Offline → Error `FoldioInlineCard`: red border + info glyph, matches phone-C framing.
  - Error → `FoldioSyncErrorBanner` with right-aligned "Retry" action: present and correct (no Figma phone draws this exact banner; the error+retry treatment is spec-driven REL-002/003 and reads correctly).
- **Scope chips (`SyncScopeChipsRow`, SyncScreen.kt:223-253):** All / Transferring / Queued / Conflicts present, selected chip filled blue, unselected chips outlined — matches Figma chip styling. Count badges suppressed at zero (W5a-1 all-zero), consistent with cache note. Conflicts chip correctly selectable (conflicts-filter golden shows it filled).
- **Conflicts-filter empty:** "No conflicts / All edits resolved." matches design cache Row 3.3 copy exactly.
- **No double-scaffold / chrome bug:** screen owns one `FoldioScaffold` with no bottom-bar slot (App.kt owns chrome per `feedback_root_column_not_scaffold`). Goldens show no stacked bars, no content under status bar. Clean.

---

## Notes for re-audit after fix
- F1 + F2 are blocking and must be re-rendered. Re-run `./gradlew :androidApp:validateDebugScreenshotTest` after the string fix + top-bar swap, then re-read the four affected goldens (synced/paused/offline/error) to confirm `Everything's synced` renders clean and the bar reads "Sync".
- F3/F4 are decisions, not defects — route through spec-analyzer + designer before treating as work.
- Responsive variants: Figma section has tablet (Row 4) + desktop (Row 5) layouts. W5a-1 is phone-portrait shell only; tablet/desktop Sync layouts are NOT in this PR's scope and are tracked as a separate responsive gate — not flagged here as the team-lead scoped this audit to the phone shell.
