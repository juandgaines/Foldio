# Settings — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Section: **Settings v2 · Recreation 2026-04-27** (`1597:9656`)
> Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1597-9656
> Spec: `docs/spec-sections/011-user-settings-spec.md`
> Date: 2026-05-07
> Cache Status: FRESH — captured from revised Figma section frame
>
> **Dark mode only.** Light variants are descoped for this iteration.
>
> **DS source of truth.** See `docs/design-cache/ds-components-inventory.md` and
> `ds-components-summary.md`. This cache references DS components by name + node ID.

---

## Why this section exists

The section subtitle authored on `1597:9658` reads:

> "Recreates legacy section 14:2 with merged master password, DS toggles,
> Encryption-status row states, and re-encryption flow aligned to the new shell."

In other words — the v1 Settings page predates the consolidated design system. v2 rebuilds
every Settings surface using the new DS components (notably `toggle` 816:190,
`encryption-status` 1625:9988, `dialog` 820:244, `radio-options` 825:281), merges separate
"sign-in password" and "encryption passphrase" into one **master password** model, and
introduces the **re-encryption flow** as a guided sequence rather than a one-shot dialog.

All requirements trace to `011-user-settings-spec.md` (account info, Wi-Fi-only sync, manual
sync, cache clearing, logout) plus `015-security-spec.md` for the master-password / re-encrypt
behaviour.

---

## Section overview screenshot

![Settings section overview](./settings-screenshots/settings-section-overview.png)

Re-capture: `get_screenshot(nodeId="1597:9656", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`

> **Per-screen node IDs**: this section is too large for `get_metadata` to return inline (the
> XML payload exceeds 91k tokens). The row-by-row breakdown below references the section root
> + screen labels. Devs should use `get_metadata` on individual rows when needed —
> recommended workflow: open the section URL above in Figma, click the row of interest, copy
> the node ID from the right-side panel, then `get_screenshot` and `get_design_context` on
> that node. Future iteration: backfill per-screen node IDs after the first round of
> implementation when scope is clear.

---

## Variable bindings

`get_variable_defs` on `1597:9656` returns `{}` — bindings inherited from DS instances.

| Where used | Token |
|---|---|
| Settings list background | `colorScheme.background` |
| Settings row pressed | `colorScheme.surfaceVariant` |
| Section header text ("Account", "Sync", "Storage", "Security") | `colorScheme.onSurfaceVariant` |
| Toggle on | `colorScheme.primary` (per `toggle` 816:190 ON state) |
| Destructive action ("Delete account", "Sign out") | `colorScheme.error` / `onError` |
| Encryption-status row — Encrypted (good) | `extended.successContainer` / `onSuccessContainer` |
| Encryption-status row — Re-encryption needed (warning) | `extended.warningContainer` / `onWarningContainer` |
| Encryption-status row — At risk (error) | `extended.errorContainer` / `onErrorContainer` |
| Manual-sync progress | `colorScheme.primary` (per `progress-bar`) |

---

## Layout shell (every Settings phone)

- Status bar (9:41 / 5G · 100%)
- `app-bar / browse` (1123:1636) — title "Settings", trailing overflow only (no search)
- Body: scrollable list of section-grouped rows (see below)
- `nav` (1052:763) BottomBar — Settings tab selected

The Settings list is a vertically scrolling list of **rows**, grouped under
`list-section-header` (1279:7378) instances. Each row is one of these primitives:

| Row primitive | Used for | DS source |
|---|---|---|
| Account row (avatar + email + chevron) | "Account" / profile entry | composed of `file-icon`-like circular avatar + text + chevron |
| Toggle row | Wi-Fi-only sync, app-lock, biometrics | `toggle` (816:190) |
| Picker row (label + value + chevron) | Theme, Language, Default folder | text-only chevron row |
| Action row (label + chevron, no value) | "Manual sync now", "Clear cache" | text-only chevron row |
| Destructive row (red label) | "Sign out", "Delete account" | red text styling on action row |
| Encryption-status row | Re-encryption / passphrase status | `encryption-status` (1625:9988) — 3 variants |
| Storage indicator embedded | "Storage" entry shows used/total inline | `storage-indicator` (838:316) |

---

## Row-by-row breakdown (read top to bottom in the section overview screenshot)

### Row 1 — Settings root + sub-screens (4 phones)

The primary navigation lattice for Settings. Each sub-screen is reached by tapping a row on
the root and pushes onto the Settings nav stack.

| # | Phone label | Body composition |
|---|---|---|
| 1.1 | **Settings root** | Scrollable list grouped into sections: **Account** (avatar + email row), **Sync** (Manual sync, Wi-Fi-only toggle), **Storage** (storage-indicator inline + Clear cache action), **Security** (encryption-status row, App lock toggle, Change master password), **About** (Version, Privacy, Terms), **Sign out** destructive row |
| 1.2 | **Account sub-screen** | Email row, Change email action, Change password action, **current password** field is required when editing email/password (per AC-011-account-edit) |
| 1.3 | **Sync sub-screen** | Wi-Fi-only `toggle` (816:190 state=On/Off), Manual sync action, "Last synced 3 minutes ago" status text, Background sync hint |
| 1.4 | **Storage sub-screen** | Large `storage-indicator` (838:316) at top showing used/total/quota, Clear cache action, "Cached files: 124 MB" detail |

![Row 1 — Settings root + sub-screens](./settings-screenshots/row-1-root-and-subscreens.png)

**Cross-spec:** AC-011-100..104 (account info), AC-011-105..107 (Wi-Fi-only sync),
AC-011-108..110 (manual sync), AC-011-111..113 (cache clearing).

---

### Row 2 — Confirmation dialogs (2 phones)

Two destructive confirmation surfaces — sign-out and clear-cache.

| # | Phone | Dialog | Buttons |
|---|---|---|---|
| 2.1 | Settings root scrim | `dialog` (820:244) destructive | "Sign out? You will need to log back in to access your files." Cancel · **Sign out** |
| 2.2 | Settings root scrim | `dialog` (820:244) destructive | "Clear cache? Cached files will be removed from this device. Your cloud data is unaffected." Cancel · **Clear** |

![Row 2 — confirmation dialogs](./settings-screenshots/row-2-confirmations.png)

**Cross-spec:** AC-011-111 (clear-cache shows confirmation), AC-011-114 (logout returns to login).

---

### Row 3 — Manual sync flow (2 phones)

| # | Phone | Body |
|---|---|---|
| 3.1 | Manual sync running | Sync row in pressed state showing inline `progress-bar` (1546:8774) Indeterminate, supporting copy "Syncing changes from your other devices..." |
| 3.2 | Manual sync complete | Sync row showing success check icon + "Synced just now" |

![Row 3 — manual sync flow](./settings-screenshots/row-3-manual-sync.png)

**Cross-spec:** AC-011-108..110 (manual sync progress + completed state). Implementation note
per spec: "manual sync" is implemented as SSE reconnect via `Last-Event-ID`, not a server-side
endpoint — the indicator reflects reconnect + replay progress.

---

### Row 4 — Sign-out result + info screens (3 phones)

| # | Phone | Body |
|---|---|---|
| 4.1 | Signed out — cleanup screen | `empty-state` (813:324) variant=Default — illustration + "Signed out · Cleaning up cached files…" + small `progress-bar` |
| 4.2 | Signed out — confirm | `empty-state` variant=Success — "Signed out successfully" + primary `button` "Back to login" |
| 4.3 | Signed out — error edge | `empty-state` variant=Error — "Could not sign out cleanly. Sign in again to retry." + primary `button` Retry |

![Row 4 — sign-out result](./settings-screenshots/row-4-signout-result.png)

**Cross-spec:** AC-011-114..116 (logout flow + session invalidation), `015` security cleanup.

---

### Row 5 — Clear-cache flow (3 phones)

| # | Phone | Body |
|---|---|---|
| 5.1 | Clear cache — confirm | Same as Row 2.2 (destructive `dialog`) |
| 5.2 | Clear cache — running | Storage screen with `progress-bar` Indeterminate + "Removing cached files…" |
| 5.3 | Clear cache — done | Storage screen with `storage-indicator` updated to lower used + small `inline-card` Info "Cache cleared. Files will re-cache as needed." |

![Row 5 — clear-cache flow](./settings-screenshots/row-5-clear-cache.png)

**Cross-spec:** AC-011-111..113 (clear-cache flow), `008` offline access (re-cache hints).

---

### Row 6 — Picker / radios (1 phone)

A picker sub-screen — likely the **language** or **default folder** picker per the section
subtitle's mention of "DS toggles" and re-use of `radio-options` (825:281).

| # | Phone | Body |
|---|---|---|
| 6.1 | Picker (radio list) | `radio-options` (825:281) full-screen list with one option selected; back arrow in app-bar; Save action confirms |

![Row 6 — picker / radios](./settings-screenshots/row-6-picker.png)

**Cross-spec:** Out of 011 spec scope ("Out of scope: Theme or appearance settings") — this
picker is therefore for **language** or **default folder destination**, not theme. Confirm
intent before implementing.

---

### Row 7 — Tablet/desktop layouts (2 large frames)

Adaptive Settings — `nav` (1052:763) Rail/Drawer variant on the left, Settings list in the
middle pane, sub-screen detail in the right pane (Master-Detail flow).

| # | Layout | Description |
|---|---|---|
| 7.1 | Tablet portrait | Rail nav | Settings list | Account detail panel |
| 7.2 | Desktop / wide tablet | Drawer nav | Settings list | Sync detail panel |

![Row 7 — tablet/desktop](./settings-screenshots/row-7-tablet-desktop.png)

**Cross-spec:** `012-device-compatibility-spec.md` AC-012-tablet/desktop.

---

### Row 8 — Destructive flows (3 phones)

The high-stakes irreversible actions clustered for design consistency.

| # | Phone | Body |
|---|---|---|
| 8.1 | Delete account — confirm | `dialog` (820:244) destructive — "Delete account? This permanently removes your account and all encrypted cloud data. This cannot be undone." Cancel · **Delete** (red) |
| 8.2 | Re-encryption needed — explanation | `empty-state` variant=Warning — "Re-encryption needed. Some files were encrypted with your old passphrase. Re-encrypt to access them on this device." + primary `button` "Re-encrypt now" |
| 8.3 | Re-encryption running | Body with `encryption-status` (1625:9988) state=Re-encrypting + `progress-bar` Determinate + "Re-encrypting 12 of 47 files…" |

![Row 8 — destructive flows](./settings-screenshots/row-8-destructive.png)

**Cross-spec:** `015-security-spec.md` (master password, re-encryption), `001-auth-sessions-spec.md`
(account deletion), `016-data-durability-spec.md` (irreversible delete warning).

---

### Row 9 — Dropdown / picker fragments (2 small mocks)

Small UI fragments — looks like inline **dropdown menus** anchored to a Settings row, or the
default-folder breadcrumb selector. Used to spec the dropdown's collapsed and expanded states.

| # | Fragment |
|---|---|
| 9.1 | Dropdown collapsed (anchored to row) |
| 9.2 | Dropdown expanded (showing options) |

![Row 9 — dropdown fragments](./settings-screenshots/row-9-dropdowns.png)

---

## States & edge cases captured (summary)

- **4 main Settings screens** (root + Account + Sync + Storage)
- **2 confirmation dialogs** (sign out, clear cache) — also reused with Row 2.2 inside Row 5
- **2-step manual sync** (running → complete)
- **3-step sign-out** (cleanup → confirm → error)
- **3-step clear-cache** (confirm → running → done)
- **1 picker / radio screen** (language or default-folder)
- **2 adaptive layouts** (tablet + desktop)
- **3 destructive / re-encryption** (delete-account, re-encryption-needed, re-encrypting)
- **2 dropdown fragments**

**Total drawn surfaces: 22.**

---

## Drift / blocked-on-DSM flags

| Component | Inventory drift | Affects |
|---|---|---|
| `toggle` (816:190, 4 variants) | drift `yes (NEW)` | Wi-Fi-only sync row, App-lock row — net-new component, ensure Compose has it before implementation |
| `encryption-status` (1625:9988, 3 variants) | drift `yes (NEW)` | Row 8.3, Security section in Row 1.1 — net-new |
| `radio-options` (825:281) | drift `yes (NEW)` | Row 6 — net-new |
| `storage-indicator` (838:316, 8 variants) | drift `?` | Row 1.4, Row 5.3 |
| `dialog` (820:244, 8 variants) | drift `yes` | Rows 2.1, 2.2, 5.1, 8.1 |
| `empty-state` (813:324, 5 variants) | drift `?` | Rows 4.1, 4.2, 4.3, 8.2 — verify Warning variant exists |
| `progress-bar` (1546:8774, 2 variants) | drift `?` | Rows 3.1, 4.1, 5.2, 8.3 — both Indeterminate and Determinate are needed |
| `inline-card` (813:293, 3 variants) | drift `yes` | Row 5.3 |
| `nav` (1052:763, 9 variants) | drift `yes` | Row 7 (Rail + Drawer) |
| `list-section-header` (1279:7378) | drift `yes (NEW)` | Used for every section header on the Settings root |

**Blocked on DSM** (cannot ship until Compose catches up):
- `toggle` — net-new (DSM-pending)
- `encryption-status` — net-new (DSM-pending)
- `radio-options` — net-new (DSM-pending)
- `list-section-header` — net-new (DSM-pending)

---

## Cross-spec link summary

| Spec | Touched by |
|---|---|
| `011-user-settings-spec.md` | Rows 1.1–1.4, 2.1, 2.2, 3.1, 3.2, 4.*, 5.* |
| `015-security-spec.md` | Rows 1.1 (Security section), 8.1, 8.2, 8.3 |
| `001-auth-sessions-spec.md` | Rows 4.* (sign-out + session cleanup), 8.1 (account deletion) |
| `016-data-durability-spec.md` | Row 8.1 (irreversible delete) |
| `008-offline-access-spec.md` | Row 5.3 (re-cache hint after clear) |
| `009-storage-management-spec.md` | Rows 1.4, 5.* (storage indicator + clear cache) |
| `012-device-compatibility-spec.md` | Row 7 (tablet + desktop adaptivity) |
| `006-multi-device-sync-spec.md` | Rows 1.3, 3.* (Wi-Fi-only + manual sync) |

---

## Screenshot capture manifest

> Per-row node IDs are not yet backfilled (see note above the row breakdown). Capture the
> section overview now; backfill per-row PNGs after a follow-up pass that walks the section
> in Figma and copies row IDs from the right-side panel.

| Target file | Source nodeId |
|---|---|
| `settings-screenshots/settings-section-overview.png` | `1597:9656` |
| `settings-screenshots/row-1-root-and-subscreens.png` | TBD — open section in Figma, copy row 1 frame ID |
| `settings-screenshots/row-2-confirmations.png` | TBD |
| `settings-screenshots/row-3-manual-sync.png` | TBD |
| `settings-screenshots/row-4-signout-result.png` | TBD |
| `settings-screenshots/row-5-clear-cache.png` | TBD |
| `settings-screenshots/row-6-picker.png` | TBD |
| `settings-screenshots/row-7-tablet-desktop.png` | TBD |
| `settings-screenshots/row-8-destructive.png` | TBD |
| `settings-screenshots/row-9-dropdowns.png` | TBD |

Re-capture with: `mcp__figma__get_screenshot(nodeId=<id>, fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

> **Per-screen enumeration blocked.** `mcp__figma__get_metadata("1597:9656")` returns a payload
> exceeding 91k tokens; the harness streams it to a single-line escaped-JSON file. The designer
> agent in this environment lacks shell access (no `jq`, no `xmllint`, no `Bash`), so the
> per-row child node IDs that the prompt asked for could not be backfilled this pass. The
> fallback row-strip approach also requires the same row IDs (each row is a sub-frame of the
> section, not a slice of the section bounding box), so only the section-overview screenshot
> was captured. The document's Row 1–9 narrative remains the canonical reference for the 22
> surfaces; per-row PNGs and per-row tree JSONs must be backfilled by a follow-up pass with
> shell access (see "Backfill instructions" below).
>
> **What was captured this pass:**
> - Section overview PNG URL (short-lived, treat as secret)
> - Partial section-overview tree JSON (root + subtitle node only) at `settings-trees/section-overview.json`
>
> **What was NOT captured this pass:**
> - 9 row-group PNGs (Row 1 root+sub-screens, Row 2 confirmations, Row 3 manual sync,
>   Row 4 sign-out, Row 5 clear-cache, Row 6 picker, Row 7 tablet/desktop, Row 8 destructive,
>   Row 9 dropdowns)
> - 9 row-group tree JSONs

| Filename | Node ID | Screenshot URL (short-lived) | Tree JSON |
|---|---|---|---|
| `settings-section-overview.png` | `1597:9656` | https://www.figma.com/api/mcp/asset/da170df0-06eb-432c-b36c-87636e7e1c1a | `settings-trees/section-overview.json` (partial) |
| `row-1-root-and-subscreens.png` | TBD | BLOCKED — row ID enumeration requires shell access | TBD |
| `row-2-confirmations.png` | TBD | BLOCKED | TBD |
| `row-3-manual-sync.png` | TBD | BLOCKED | TBD |
| `row-4-signout-result.png` | TBD | BLOCKED | TBD |
| `row-5-clear-cache.png` | TBD | BLOCKED | TBD |
| `row-6-picker.png` | TBD | BLOCKED | TBD |
| `row-7-tablet-desktop.png` | TBD | BLOCKED | TBD |
| `row-8-destructive.png` | TBD | BLOCKED | TBD |
| `row-9-dropdowns.png` | TBD | BLOCKED | TBD |

**To materialize the section overview PNG (run in shell with internet access):**
```bash
mkdir -p docs/design-cache/settings-screenshots
curl -fsSL -o docs/design-cache/settings-screenshots/settings-section-overview.png \
  "https://www.figma.com/api/mcp/asset/da170df0-06eb-432c-b36c-87636e7e1c1a"
```
URL expires — re-run `mcp__figma__get_screenshot(nodeId="1597:9656")` if it returns 404.

**Backfill instructions for per-row IDs (next pass — needs shell access):**
1. Read the streamed metadata file:
   `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/a99ff60b-cf9f-4a4b-a944-3a06db621332/tool-results/mcp-figma-get_metadata-1778167892251.txt`
2. Extract the inner XML: `jq -r '.[].text' <file>` → pipe to a real XML parser.
3. Find all direct children of `1597:9656` whose `name` starts with "Row " (Row 1, Row 2, …).
4. For each row frame, capture both the screenshot (`get_screenshot`) and metadata
   (`get_metadata`) and save under `docs/design-cache/settings-screenshots/` and
   `docs/design-cache/settings-trees/` respectively.
5. Update this Provenance table with the resolved IDs and PNG paths.
