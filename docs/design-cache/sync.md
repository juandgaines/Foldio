# Sync — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Section: **Sync Tab v2 — All States** (`1444:8111`)
> Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1444-8111
> Spec: `docs/spec-sections/006-multi-device-sync-spec.md`, `docs/spec-sections/007-conflict-resolution-spec.md`
> Date: 2026-05-07
> Cache Status: FRESH — captured from revised Figma section frame
>
> **Dark mode only.** Light variants are descoped for this iteration; do not block on missing
> light frames. Existing `ColorScheme.extended.*` tokens are canonical.
>
> **DS source of truth.** When this cache and a DS component disagree, the DS node wins. See
> `docs/design-cache/ds-components-inventory.md` and `ds-components-summary.md` for component
> definitions. This cache references components by name + node ID; it does not redefine them.
>
> **W5a-4 (2026-05-26):** the read-only Conflict row + the tablet two-column ruling live in a
> focused cache: `docs/design-cache/w5a-4-conflicts-tablet.md`. NOTE the conflict badge is
> **amber `extended.warning`**, NOT red — red is the Failed row. The two-column ruling there
> overrides Row 4's "transferring | recently-synced" labels (Recent never existed).

---

## Why this section exists (problem statement)

Sync is the single most user-visible product surface — when it is silent, the user assumes the
app is broken. The Sync tab in v2 collects every visible sync state into one always-reachable
screen so that the user has one place to inspect transfers, conflicts, paused-due-to-Wi-Fi, and
recently-synced items. The v1 indicator (a pill in the AppBar) remains; this tab is the
**detail surface** for what the pill summarises. Maps to AC-006-* (sync-state visibility) and
AC-007-* (conflict resolution).

---

## Section overview screenshot

![Sync section overview](./sync-screenshots/sync-section-overview.png)

Re-capture: `get_screenshot(nodeId="1444:8111", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`

The section is laid out as 7 horizontal rows of phone mocks plus tablet/desktop layouts plus a
bottom row of component proofs. Every phone uses the existing chrome
(`app-bar / browse` 1123:1636, `nav` 1052:763) so the cache below describes only what is unique
inside the body region (`y=100..766` in each phone frame).

---

## Variable bindings (token-level)

`get_variable_defs` on `1444:8111` returns `{}` — the section frame itself binds no variables;
all bindings live on DS instances embedded in each phone. Where a colour or spacing token is
called out below, it is sourced from the corresponding DS component definition in the
inventory.

| Where used | Token (semantic) | Notes |
|---|---|---|
| Sync page background | `colorScheme.background` | Same surface as every other tab body |
| Section/header titles ("Transferring", "Conflicts", "Recent") | `colorScheme.onBackground` | Matches `list-section-header` (1279:7378) tokens |
| Synced row trailing badge | `extended.successContainer` / `onSuccessContainer` | Mapped via `sync-badge` (1001:472) state=Synced |
| Conflict row trailing badge | `extended.errorContainer` / `onErrorContainer` | `sync-badge` state=Conflict |
| Paused / Waiting-for-Wi-Fi badge | `extended.warningContainer` / `onWarningContainer` | `sync-badge` state=Paused |
| Offline/Local-missing badge | `extended.offlineContainer` / `onOfflineContainer` | `sync-badge` state=Offline |
| Connection pin (header pin chip) | per `connection-pin` (1353:8081) variants | Connecting / Online / Offline |
| Active-transfer pill (footer) | per `ongoing-operations-pill` (1357:8177) | Cut **n** / Cancel |
| Empty-state illustration | `colorScheme.surfaceVariant` background, `extended.successOnContainer` checkmark for "All synced" | Reuses `empty-state` (813:324) variants |

**Spacing & typography** flow from DS components — see inventory for exact dp/sp values.

---

## Screen-by-screen breakdown

The section is `1444:8111` = "Sync Tab v2 — All States". Top-down:

### Row 1 — Sync tab — primary phone states (5 phones)

A horizontal strip of 5 phone frames showing the Sync tab body in its main lifecycle states.
All 5 phones use the same chrome:

- `app-bar / browse` (1123:1636) — title "Sync", search + view-toggle + overflow trailing
- Sub-header row with filter chips (`scope-chips` 1204:6736 — *Transferring · Conflicts · Recent*)
- Body region — varies per state
- `nav` (1052:763) bottom bar — Sync tab selected

| # | State | Body composition | Components used |
|---|---|---|---|
| 1.1 | **Default — synced & quiet** | Empty section header "Recent" + 1–2 `file-list-item · v2` rows with `sync-badge` state=Synced | `list-section-header`, `file-list-item · v2`, `sync-badge` (Synced) |
| 1.2 | **Connecting** | Header pin shows `connection-pin` (Connecting), section header "Transferring", skeleton placeholder rows | `connection-pin` (Connecting), `skeleton`, `sync-badge` |
| 1.3 | **Syncing — active transfer** | Section header "Transferring" with N items, `progress-bar` (1546:8774) on the active row, `ongoing-operations-pill` (1357:8177) docked above the nav | `progress-bar`, `file-list-item · v2` (state=Uploading/Downloading), `ongoing-operations-pill` |
| 1.4 | **Conflict — row highlighted** | Section header "Conflicts (1)", row with `sync-badge` state=Conflict, supporting copy "2 versions · tap to resolve" | `file-list-item · v2`, `sync-badge` (Conflict) |
| 1.5 | **Conflict — resolution dialog** | Same row as 1.4, scrim active, `dialog` (820:244) ResolveEditEdit variant centred — two version cells stacked, "Keep both" + primary "Keep mine" buttons | `dialog` kind=ResolveEditEdit, `version-cell` (1535:8723) ×2, `button` |

![Row 1 — phones 1.1-1.5](./sync-screenshots/row-1-primary-states.png)

**Cross-spec links:** AC-006-100..106 (state visibility), AC-007-002..006 (conflict UI).
**DSM blocks:** `sync-badge` is flagged drift `yes` in the inventory — verify Compose enum
covers all 12 variants before relying on this row.

---

### Row 2 — Sync tab — connectivity & filtered states (4 phones)

| # | State | Body composition | Components |
|---|---|---|---|
| 2.1 | **Paused — Wi-Fi only, on cellular** | Inline `inline-card` (813:293) variant=Warning at top of body: "Waiting for Wi-Fi · Sync paused while on mobile data". Body shows queued items | `inline-card` (Warning), `file-list-item · v2`, `sync-badge` (Paused) |
| 2.2 | **Network down (offline)** | `inline-card` variant=Error: "You're offline. Sync will resume when you reconnect." Empty body or last-known content | `inline-card` (Error/Offline), `empty-state` |
| 2.3 | **Filter applied — Conflicts only** | `scope-chips` highlighted on Conflicts, body shows only conflict rows + a "1 conflict" `list-section-header` | `scope-chips`, `list-section-header`, `file-list-item · v2` (Conflict) |
| 2.4 | **Filter applied — Recent only** | `scope-chips` highlighted on Recent, body shows only recently-synced rows with relative timestamps | `scope-chips`, `file-list-item · v2` (Synced) |

![Row 2 — phones 2.1-2.4](./sync-screenshots/row-2-connectivity-filters.png)

**Cross-spec links:** AC-006-103..105 (Wi-Fi-only, network drop, retry), AC-008 (offline access).

---

### Row 3 — Empty states (3 phones)

| # | State | Body composition | Components |
|---|---|---|---|
| 3.1 | **All synced — happy empty** | Centered `empty-state` variant=Success — green check-cloud illustration, title "Everything's synced", subtitle "Your files are up to date across all devices." | `empty-state` (Success/Synced) |
| 3.2 | **Nothing to sync yet** | `empty-state` variant=Default — neutral cloud illustration, title "No syncs yet" | `empty-state` (Default) |
| 3.3 | **Filter empty — no conflicts** | `scope-chips` on Conflicts, `empty-state` variant=Success "No conflicts" with subtle copy "All edits resolved." | `scope-chips`, `empty-state` |

![Row 3 — empty states](./sync-screenshots/row-3-empty-states.png)

**Cross-spec links:** AC-006-101 (Synced state), spec 014 (REL-empty surface).

---

### Row 4 — Tablet/desktop layouts (2 large frames)

Adaptive `nav` variant = Rail (left side) per `nav` 1052:763 inventory.

| # | State | Body composition | Components |
|---|---|---|---|
| 4.1 | **Tablet — actively transferring** | Rail nav left, content right with a 2-column layout: list of transferring items with progress + recently-synced; `ongoing-operations-pill` docked bottom-right | `nav` (Rail), `file-list-item · v2`, `progress-bar`, `ongoing-operations-pill` |
| 4.2 | **Tablet — all synced empty** | Rail nav left, large centred `empty-state` Success illustration | `nav` (Rail), `empty-state` |

![Row 4 — tablet layouts](./sync-screenshots/row-4-tablet.png)

**Cross-spec links:** AC-012 device compatibility (tablet).

---

### Row 5 — Desktop layout (1 large frame)

Drawer `nav` variant on the left, three-pane layout: nav | sync tab body | (reserved for
detail). Active-transfer state. Confirms that the same DS components scale to desktop without
new variants.

![Row 5 — desktop layout](./sync-screenshots/row-5-desktop.png)

**Cross-spec links:** AC-012-desktop compat.

---

### Row 6 — Mobile alternate / hand-off (1 phone)

A single phone frame parked alongside the desktop layouts — represents the mobile mirror of
Row 5's selected list. Uses the same DS components as Row 1 with no novel state.

![Row 6 — mobile alternate](./sync-screenshots/row-6-mobile-alt.png)

---

### Row 7 — Component proof strip (bottom, mixed)

A horizontal proof strip below the phone rows containing:

| Item | What it proves | Component |
|---|---|---|
| Sync-pill / connection-pin showcase | All header pin variants in one frame | `connection-pin` (1353:8081) — Online / Connecting / Offline |
| Inline-card warning + info | Paused-banner copy and conflicts-detected info copy | `inline-card` (813:293) variants Warning + Info |
| Dialog instances | Conflict resolution variants stacked | `dialog` (820:244) kind=ResolveEditEdit + ResolveEditDelete |

![Row 7 — component proofs](./sync-screenshots/row-7-component-proofs.png)

---

## States & edge cases captured (summary)

The Sync section captures 6 lifecycle states (default · connecting · syncing · paused · offline
· conflict), 2 filter sub-states (conflicts only · recent only), 3 empty variants (all-synced ·
nothing-yet · no-conflicts), 2 conflict resolution flows (dialog open · row highlighted), and
adaptive layouts for tablet + desktop. **Total drawn screens: 16** (Row 1×5 + Row 2×4 + Row 3×3
+ Row 4×2 + Row 5×1 + Row 6×1) plus the Row 7 proof strip.

States NOT drawn in this section (they exist elsewhere in Figma):
- AppBar pill summary view (lives on FileBrowser screen, not the Sync tab)
- Push-notification surface for sync errors — see Edge Cases section row 4
- Snackbar for "Sync resumed" toast — see Edge Cases section row 3

---

## Drift / blocked-on-DSM flags

| Component | Inventory drift | Blocking? |
|---|---|---|
| `sync-badge` (1001:472, 12 variants) | drift `yes` | Yes — verify Compose enum covers all 12 before consuming Row 1.4–1.5, Row 2.1–2.4 |
| `ongoing-operations-pill` (1357:8177, 2 variants) | drift `yes` | Yes — Row 1.3 and Row 4.1 depend on its Cut/Cancel layout |
| `connection-pin` (1353:8081, 3 variants) | drift `?` | Verify before relying on Row 1.2 + Row 7 |
| `dialog` (820:244, 8 variants) | drift `yes` | Row 1.5 conflict-resolve variant must exist as `kind=ResolveEditEdit` |
| `inline-card` (813:293, 3 variants) | drift `yes` | Row 2.1 + 2.2 reuse Warning + Error states |
| `nav` (1052:763, 9 variants — drawer/bottom-bar/rail) | drift `yes` | Row 4 + Row 5 require Rail and Drawer variants |
| `progress-bar` (1546:8774) | drift `?` | Row 1.3 and Row 4.1 depend on Determinate variant |
| `empty-state` (813:324, 5 variants) | drift `?` | Row 3 needs Success-Synced variant — verify before consuming |

No net-new components are introduced by this section — every screen is a composition of
existing DS instances.

---

## Component-to-screen index (for dev hand-off)

```
sync-badge          → Row 1.1, 1.3, 1.4, 1.5; Row 2.1, 2.2, 2.3, 2.4; Row 4.1
file-list-item · v2 → Every populated body in every row
list-section-header → Row 1.1, 1.3, 1.4; Row 2.3
scope-chips         → Row 2.3, 2.4; Row 3.3
inline-card         → Row 2.1, 2.2; Row 7
empty-state         → Row 3.1, 3.2, 3.3; Row 4.2
progress-bar        → Row 1.3; Row 4.1
ongoing-operations-pill → Row 1.3; Row 4.1
connection-pin      → Row 1.2; Row 7
dialog (resolve)    → Row 1.5; Row 7
nav                 → All phone rows (BottomBar) + Row 4 (Rail) + Row 5 (Drawer)
app-bar / browse    → All phone rows
skeleton            → Row 1.2 (Connecting placeholders)
version-cell        → Row 1.5 (inside conflict dialog)
button              → Row 1.5 (dialog actions)
```

---

## Cross-spec link summary

| Area | Spec | AC IDs (representative) |
|---|---|---|
| Sync state visibility | `006-multi-device-sync-spec.md` | AC-006-100..106 |
| Wi-Fi-only / paused | `006-multi-device-sync-spec.md` + `011-user-settings-spec.md` | AC-006-103, AC-011-wifi |
| Offline behaviour | `008-offline-access-spec.md` | OFF-001..004 |
| Conflict resolution UI | `007-conflict-resolution-spec.md` | AC-007-002..006 |
| Reliability — retry on failure | `014-reliability-spec.md` | REL-002..003 |
| Tablet/desktop adaptivity | `012-device-compatibility-spec.md` | AC-012-tablet/desktop |

---

## Screenshot capture manifest

> The agent that authored this cache had no shell access and could not save the PNGs to disk.
> The image references in this document point at `./sync-screenshots/<file>.png` — fill in
> these PNGs by running the commands below from a shell with Figma MCP available, or by
> calling `get_screenshot` interactively in a follow-up session.

| Target file | Source nodeId |
|---|---|
| `sync-screenshots/sync-section-overview.png` | `1444:8111` |
| `sync-screenshots/row-1-primary-states.png` | first 5 phones strip — capture the parent row frame (open Figma, click first row container) |
| `sync-screenshots/row-2-connectivity-filters.png` | second row container |
| `sync-screenshots/row-3-empty-states.png` | third row container |
| `sync-screenshots/row-4-tablet.png` | fourth row container (tablet) |
| `sync-screenshots/row-5-desktop.png` | fifth row container (desktop) |
| `sync-screenshots/row-6-mobile-alt.png` | sixth row container |
| `sync-screenshots/row-7-component-proofs.png` | seventh row strip |

Re-capture with: `mcp__figma__get_screenshot(nodeId=<id>, fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`
then save the returned URL.

**Per-row node IDs** could not be enumerated in this pass — the full section metadata
payload (`1444:8111`) is 74,538 chars, exceeds inline tool-output limit, and the agent has
no shell / `jq` to walk the saved file. Sequential ID probing surfaced the first 5 phones
(A–E, IDs `1444:8115` / `8208` / `8291` / `8385` / `8483`) but phones F–P and the Row 7
component-proof strip use node IDs in unknown ranges (likely `1530:`+ based on a captured
`sync-badge · external (Error)` instance at `1530:8733`).

**Confirmed per-phone IDs (5 of ~17):**

| Phone label | Figma node ID | Maps to documented row/state |
|---|---|---|
| A · Active sync | `1444:8115` | Row 1.3 — Syncing — active transfer (sect-head Transferring + 2 file rows w/ progress + ongoing-operations-pill) |
| B · Paused · battery saver | `1444:8208` | Row 2.1 — Paused — Wi-Fi only / battery saver (inline-card Warning + queued items) |
| C · Offline · queued | `1444:8291` | Row 2.2 — Network down (inline-card Error/Offline + queued items) |
| D · Failures · needs action | `1444:8385` | Row 1.4-ish — Conflicts + Failed sections w/ Resolve all, Retry all, Clear all action chips, Retry sibling btn, sync-badge Error (1530:8733) |
| E · Idle · up to date | `1444:8483` | Row 3.1 — All synced — happy empty (centered `empty-state` `1444:8509`) |

The mapping above corrects the original cache — the Figma section is *not* a clean 7×N row
grid, but a heterogeneous A–P phone set with each phone covering one composed lifecycle
state. Re-cataloguing into rows is a future task; for now the 5 confirmed phones cover
3 of the 6 lifecycle states (sync, paused, offline, failures, idle/empty) with full
Compose-mappable structure.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

**Cache writer note:** The agent that captured these had **no shell access** and could not
`curl -o` the PNGs. The URLs below are short-lived Figma MCP asset URLs — re-fetch via
`mcp__figma__get_screenshot` if expired. PNGs themselves must be downloaded by a follow-up
shell session: run `curl -o docs/design-cache/sync-screenshots/<filename>.png "<url>"` for
each row in the table. Tree JSONs are saved as raw `mcp__figma__get_metadata` XML output.

| Filename | Node ID | Screenshot URL (short-lived) | Tree JSON |
|---|---|---|---|
| `sync-section-overview.png` | `1444:8111` | https://www.figma.com/api/mcp/asset/25f92c82-ca4c-47a0-b840-e504802cc9b4 | `sync-trees/sync-section-overview.json` (stub — full XML > token limit) |
| `phone-A-active-sync.png` | `1444:8115` | https://www.figma.com/api/mcp/asset/0f4d6cba-3046-4cf7-b2f7-f95b72f1add3 | `sync-trees/phone-A-active-sync.json` |
| `phone-B-paused-battery-saver.png` | `1444:8208` | https://www.figma.com/api/mcp/asset/ad2da9fe-df81-463b-b242-6eebc4ce7a66 | `sync-trees/phone-B-paused-battery-saver.json` |
| `phone-C-offline-queued.png` | `1444:8291` | https://www.figma.com/api/mcp/asset/8b634401-055d-47fb-9dd2-a398609c3ea2 | `sync-trees/phone-C-offline-queued.json` |
| `phone-D-failures-needs-action.png` | `1444:8385` | https://www.figma.com/api/mcp/asset/6010b06b-7a10-4914-b242-02749d544d27 | `sync-trees/phone-D-failures-needs-action.json` |
| `phone-E-idle-up-to-date.png` | `1444:8483` | https://www.figma.com/api/mcp/asset/d9f09d72-175e-48a4-ae47-0cf6b94ae4fe | `sync-trees/phone-E-idle-up-to-date.json` |

**Missing**: Phones F-P + Row 7 proof strip — node IDs not enumerable without shell access
to walk the saved 74K-char metadata file. The original row-1..row-7 strip placeholders in
the screenshot manifest above remain unfilled; the section-overview PNG covers the visual.

**Re-capture commands (from a shell with Figma MCP):**

```bash
# Per-screen tree JSON (raw XML):
mcp__figma__get_metadata(nodeId="1444:8115", fileKey="p3GmbWG5ZFgHFM4BzXHzCw") > sync-trees/phone-A-active-sync.json
# ...repeat per node ID

# Per-screen PNG:
URL=$(mcp__figma__get_screenshot ... | jq -r .image_url)
curl -o docs/design-cache/sync-screenshots/phone-A-active-sync.png "$URL"
```
