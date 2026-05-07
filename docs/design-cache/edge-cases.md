# Edge Cases — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Section: **Edge Cases v2 · Recreation 2026-04-26** (`1578:8774`)
> Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1578-8774
> Spec coverage: `008-offline-access-spec.md`, `014-reliability-spec.md`,
> `015-security-spec.md`, `006-multi-device-sync-spec.md`, `001-auth-sessions-spec.md`,
> `002-file-folder-management-spec.md`, `003-upload-download-spec.md`
> Date: 2026-05-07
> Cache Status: FRESH — captured from revised Figma section frame
>
> **Dark mode only.** Light variants are descoped for this iteration.
>
> **DS source of truth.** Every phone in this section is a composition of pre-existing DS
> components. Reference `docs/design-cache/ds-components-inventory.md` and `ds-components-summary.md`
> when implementing. Components used: `app-bar` (1123:1601), `nav` (1052:715), `dialog` (820:244 —
> defaults preserved when sensible), `inline-card` (813:293), `snackbar` (820:192),
> `push-notification` (1556:8825), `name-collision-dialog` (1159:3134) — verbatim from the
> section subtitle on `1578:8776`.

---

## Why this section exists

Edge cases are the surfaces the user sees when something is unhappy. They are usually
afterthoughts during feature work, which is exactly why they need a single recreation page —
it forces every confirmation, every system push, every snackbar, every inline banner to be
authored from the same DS components instead of being one-off handcoded copy. This section is
the catalogue we point devs at when they ask "what should the dialog look like for X?".

---

## Section overview screenshot

![Edge Cases section overview](./edge-cases-screenshots/edge-cases-section-overview.png)

Re-capture: `get_screenshot(nodeId="1578:8774", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`

---

## Variable bindings

`get_variable_defs` on `1578:8774` returns `{}` — bindings are inherited from each DS
instance. See the inventory for component-level token definitions. Notable semantic colours
referenced by phones in this section:

| Where used | Token |
|---|---|
| Destructive dialog primary action ("Delete", "Sign out") | `colorScheme.error` / `onError` |
| Storage-full info dialog primary action | `colorScheme.primary` / `onPrimary` |
| Snackbar success (upload completed, link generated) | `extended.successContainer` / `onSuccessContainer` |
| Snackbar error (sync failed) | `extended.errorContainer` / `onErrorContainer` |
| Snackbar warning (cellular sync paused) | `extended.warningContainer` / `onWarningContainer` |
| Inline-card backgrounds | `extended.{warning,info,error}Container` per variant |

---

## Row 1 — Confirmation dialogs (5 phones · `1578:8777`)

Header label (1578:8778): "Row 1 — Confirmation dialogs · 5 phones · dialog 820:244 +
name-collision-dialog 1159:3134"

| # | Figma node | Phone label | Body / behind dialog | Dialog | Cross-spec |
|---|---|---|---|---|---|
| 1.1 | `1578:8780` | Delete single file | Files browser body shows `report_q3.pdf 2.4 MB`, `designs.fig 12 MB`, `meeting.md 4 KB` (3× `file-list-item · v2`) | `dialog` (1578:8813) — destructive, "Delete report_q3.pdf? This file will be permanently removed from your library and your other devices." Cancel / **Delete** | `002-file-folder-management-spec.md` AC-002-delete; `016-data-durability-spec.md` |
| 1.2 | `1578:8853` | Delete batch (4 files) | Files body shows 4 files marked "Selected" (banner_q3.png, banner_q4.png, logo.svg, wordmark.svg) | `dialog` (1578:8891) — destructive, "Delete 4 files?" | `002` AC-002-batch-delete |
| 1.3 | `1578:8931` | Storage full | Empty body | `dialog` (1578:8949) — info, "Storage full — Clean up cached files or free up cloud space to keep syncing." Buttons: I haven't used / **Try again** | `009-storage-management-spec.md` |
| 1.4 | `1578:8989` | Name collision | Empty body | `name-collision-dialog` (1578:9007) — "A file with this name already exists" + value `Q4 Report v2026.pdf` + radio for Replace / Keep both | `002` AC-002-rename, `name-collision` |
| 1.5 | `1578:9048` | Clear cache? | Empty body | `dialog` (1578:9066) — destructive, "Clear cache? Cached files will be removed from this device. Your cloud data is unaffected." Cancel / **Sign out** label appears in mock — read as "Clear" / **Sign out** of cache action | `011-user-settings-spec.md` cache clearing; `015-security-spec.md` |

![Row 1 — confirmation dialogs](./edge-cases-screenshots/row-1-confirmations.png)

**Drift flag:** `dialog` (820:244) drift `yes` — verify destructive variant button styling
matches inventory before reusing.

---

## Row 2 — Sync & auth (4 phones · `1581:9020`)

Header label (1581:9021): "Row 2 — Sync & auth · 4 phones · F G H I"

| # | Figma node | Phone label | Body / dialog | Components | Cross-spec |
|---|---|---|---|---|---|
| 2.1 | `1581:9023` | Conflict resolution surface | Body shows `banner_final.png · Conflict · 2 versions` and `notes.md · Synced` rows; dialog (`1581:9051`) prompts which version to keep | `file-list-item · v2` (Conflict + Synced badges), `dialog` ResolveEditEdit | `007-conflict-resolution-spec.md` AC-007-002..006 |
| 2.2 | `1581:9102` | Local file missing (cache evicted) | Body shows `contract.pdf · Available offline` and `draft_v2.docx · Local file missing` rows; dialog (`1581:9130`) explains "Local file missing" with Re-download / Cancel | `file-list-item · v2` (Available-offline + Local-missing badges), `dialog` info | `008-offline-access-spec.md` OFF-002, `004-file-preview-spec.md` (offline preview unavailable) |
| 2.3 | `1581:9170` | Forgot passphrase — explanation | Centred `empty-state` (`1581:9187`-1190) — "Forgot passphrase. Your passphrase cannot be recovered. If you have lost it, you will need to create a new account." with single `button` Sign-out CTA | `empty-state`, `button` | `001-auth-sessions-spec.md` (passphrase recovery), `015-security-spec.md` (E2E key management) |
| 2.4 | `1581:9216` | Lost passphrase — confirmation | Empty body, `dialog` (`1581:9234`) — destructive variant: "Have you saved your passphrase? Without it, your encrypted files cannot be opened on a new device." Cancel / **Yes, I've saved it** | `dialog` destructive | `001` passphrase confirmation, `015` |

![Row 2 — sync & auth](./edge-cases-screenshots/row-2-sync-auth.png)

**Drift flag:** `name-collision-dialog` (1159:3134) drift `?` — Row 1.4 only — verify radio
styling matches inventory.

---

## Row 3 — Snackbar showcase (1 phone · `1582:9213`)

Header label (1582:9214): "Row 3 — Snackbar showcase · 1 phone · 5 snackbar 820:192 instances"

A single phone (`1582:9216`) showing the Files screen with 5 stacked `snackbar` instances
running down the body, each demonstrating a different state of the DS `snackbar`:

| Slot | Figma node | Likely snackbar variant | Cross-spec |
|---|---|---|---|
| 3.1 | `1582:9243` | Success — "Upload complete" | `003-upload-download-spec.md` |
| 3.2 | `1582:9248` | Info — "Sync resumed" | `006` AC-006-104 |
| 3.3 | `1582:9255` | Warning — "Waiting for Wi-Fi" | `006` AC-006-103 |
| 3.4 | `1582:9260` | Error with action — "Sync failed · Retry" | `014-reliability-spec.md` REL-002 |
| 3.5 | `1582:9265` | Neutral with action — "File moved · Undo" | `002` move-undo |

![Row 3 — snackbar showcase](./edge-cases-screenshots/row-3-snackbars.png)

**Drift flag:** `snackbar` (820:192, 6 variants) drift `?` — confirm Compose covers all 5 of
the variants demonstrated here.

---

## Row 4 — System push notifications (4 cards · `1582:9296`)

Header label (1582:9297): "Row 4 — System push notifications · 4 cards · push-notification 1556:8825"

These are platform-OS notifications, NOT in-app composables. The DS component
`push-notification` (1556:8825) is a Figma-only mock used to spec copy + icon — Compose does
not render this; it lives in `androidMain` notification builders / `iosMain`
`UNUserNotificationCenter` payload code.

| Slot | Figma node | Approximate copy | Cross-spec |
|---|---|---|---|
| 4.1 | `1582:9300` | Sync-progress notification (foreground service) | `006` AC-006-100, AC-014 reliability |
| 4.2 | `1582:9316` | Sync-complete | `006` AC-006-101 |
| 4.3 | `1582:9327` | Sync-failed (with retry action) | `014` REL-002 |
| 4.4 | `1582:9341` | Conflict-detected | `007-conflict-resolution-spec.md` |

![Row 4 — push notifications](./edge-cases-screenshots/row-4-push-notifications.png)

**Drift flag:** `push-notification` is platform-OS only — inventory lists it as `n/a (platform)`.
Devs read the copy/icon from this row and implement in native notification builders.

---

## Row 5 — Inline banners (3 cards · `1582:9355`)

Header label (1582:9356): "Row 5 — Inline banners · 3 cards · inline-card 813:293
(Warning · Info · Error)"

Three `inline-card` instances stacked horizontally proving the Warning / Info / Error variants
in a row.

| Slot | Figma node | Variant | Typical use |
|---|---|---|---|
| 5.1 | `1582:9358` | Warning | "Cellular data — sync paused" |
| 5.2 | `1582:9365` | Info | "New version available" |
| 5.3 | `1582:9372` | Error | "Couldn't sync — Retry" |

![Row 5 — inline banners](./edge-cases-screenshots/row-5-inline-banners.png)

**Drift flag:** `inline-card` (813:293) drift `yes` — confirm Compose has all 3 variants with
matching tokens.

---

## Section 3 — Notion-flagged missing scenarios (5 phones · `1586:9344`)

Header label (1586:9345): "Row M — Missing scenarios from Notion"

These are scenarios surfaced from the Notion missing-scenarios review and stitched into the
recreation page so we have a Figma authority for them.

| # | Figma node | Phone label | Body / dialog | Components | Cross-spec |
|---|---|---|---|---|---|
| M.1 | `1586:9347` | Upload completed snackbar (in-place) | Files body with 2 file rows; bottom `snackbar` (1586:9374) on body — success state | `file-list-item · v2`, `snackbar` (success) | `003-upload-download-spec.md` AC-003-success |
| M.2 | `1586:9403` | Shared link generated | Body with `design.pdf · Shared link generated` row + bottom `snackbar` (1586:9425) "Link copied to clipboard" | `file-list-item · v2`, `snackbar` (info) | `002` share-link feature |
| M.3 | `1586:9456` | Share via link with QR | Body + `dialog` (1586:9479) containing QR `Frame 1` (1564:10490 — 100×100 QR) and Copy / Share buttons | `dialog` info, embedded QR frame | `002` share-link / QR |
| M.4 | `1586:9582` | Bulk delete confirm | Body with 2 files (`design.pdf 3 MB`, `brief.docx 88 KB`) + destructive `dialog` (1586:9610) "Delete 2 files?" | `file-list-item · v2`, `dialog` destructive | `002` batch-delete |
| M.5 | `(implied — see screenshot — bottom-right)` | Offline retry / push-notification | Push-notification card stacked separately — already covered by Row 4.3 | `push-notification` | `014` REL-002 |

![Section M — missing scenarios](./edge-cases-screenshots/row-m-missing-scenarios.png)

---

## States & edge cases captured (summary)

- **5 confirmation dialogs** (delete-single, delete-batch, storage-full, name-collision, clear-cache)
- **4 sync/auth surfaces** (conflict-resolve, local-file-missing, forgot-passphrase explanation, lost-passphrase confirm)
- **5 snackbar variants** in one phone (success, info, warning, error+retry, neutral+undo)
- **4 system push notifications** (sync-progress, sync-complete, sync-failed, conflict-detected)
- **3 inline-card variants** (warning, info, error)
- **5 Notion-flagged scenarios** (upload-complete, link-generated, share-QR, bulk-delete, offline-retry)

**Total drawn surfaces: 26.**

---

## Drift / blocked-on-DSM flags

| Component | Inventory drift | Affects |
|---|---|---|
| `dialog` (820:244, 8 variants) | drift `yes` | Rows 1.1, 1.2, 1.3, 1.5, 2.1, 2.2, 2.4, M.3, M.4 |
| `inline-card` (813:293, 3 variants) | drift `yes` | Row 5 |
| `snackbar` (820:192, 6 variants) | drift `?` | Row 3, M.1, M.2 |
| `name-collision-dialog` (1159:3134) | drift `?` | Row 1.4 |
| `file-list-item · v2` (1375:8169, 75 variants) | drift `yes` | Most phone bodies — the badge sub-states (Conflict, Available-offline, Local-missing, Selected, Synced) all need verification |
| `push-notification` | n/a (platform) | Row 4 — devs implement in native, not Compose |

No net-new components are introduced.

---

## Cross-spec link summary

| Spec | Rows it touches |
|---|---|
| `001-auth-sessions-spec.md` | 2.3, 2.4 |
| `002-file-folder-management-spec.md` | 1.1, 1.2, 1.4, M.2, M.3, M.4 |
| `003-upload-download-spec.md` | M.1, Row 4.1 (sync-progress) |
| `004-file-preview-spec.md` | 2.2 (offline-cached preview unavailable) |
| `006-multi-device-sync-spec.md` | 2.1, 3.2..3.5, 4.1..4.4 |
| `007-conflict-resolution-spec.md` | 2.1, 4.4 |
| `008-offline-access-spec.md` | 2.2, 5.1 (cellular pause), M.5 |
| `009-storage-management-spec.md` | 1.3 |
| `011-user-settings-spec.md` | 1.5 |
| `014-reliability-spec.md` | 3.4, 4.3, 5.3 |
| `015-security-spec.md` | 1.5, 2.3, 2.4 |
| `016-data-durability-spec.md` | 1.1, 1.2, M.4 |

---

## Screenshot capture manifest

| Target file | Source nodeId |
|---|---|
| `edge-cases-screenshots/edge-cases-section-overview.png` | `1578:8774` |
| `edge-cases-screenshots/row-1-confirmations.png` | `1578:8777` |
| `edge-cases-screenshots/row-2-sync-auth.png` | `1581:9020` |
| `edge-cases-screenshots/row-3-snackbars.png` | `1582:9213` |
| `edge-cases-screenshots/row-4-push-notifications.png` | `1582:9296` |
| `edge-cases-screenshots/row-5-inline-banners.png` | `1582:9355` |
| `edge-cases-screenshots/row-m-missing-scenarios.png` | `1586:9344` |

Re-capture with: `mcp__figma__get_screenshot(nodeId=<id>, fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

**Cache writer note:** The agent that captured these had **no shell access** and could not
`curl -o` the PNGs. URLs below are short-lived Figma MCP asset URLs — they expire and must
be re-fetched. PNGs must be downloaded by a follow-up shell session via
`curl -o docs/design-cache/edge-cases-screenshots/<filename>.png "<url>"`. Tree JSONs are
saved as raw `mcp__figma__get_metadata` XML output (extension is `.json` per convention but
content is XML — the kmp-visual-comparison `normalize_figma.py` script accepts XML).

### Section + row-level captures

| Filename | Node ID | Screenshot URL | Tree JSON |
|---|---|---|---|
| `edge-cases-section-overview.png` | `1578:8774` | https://www.figma.com/api/mcp/asset/f92f06c6-f8cc-401b-8fda-a993d1484ae1 | (overview — exceeds token limit; use per-row trees) |
| `row-1-confirmations.png` | `1578:8777` | https://www.figma.com/api/mcp/asset/c91779d1-4b94-4316-b793-45dae5bb00a3 | `edge-cases-trees/row-1-confirmations.json` |
| `row-2-sync-auth.png` | `1581:9020` | https://www.figma.com/api/mcp/asset/b48bf55e-9854-4168-a91d-7284258efb40 | `edge-cases-trees/row-2-sync-auth.json` |
| `row-3-snackbars.png` | `1582:9213` | https://www.figma.com/api/mcp/asset/4ad91c5b-26fa-4605-9406-f27ab8332105 | `edge-cases-trees/row-3-snackbars.json` |
| `row-4-push-notifications.png` | `1582:9296` | https://www.figma.com/api/mcp/asset/9c754ec2-09ff-4c98-b961-d6154bf416f7 | `edge-cases-trees/row-4-push-notifications.json` |
| `row-5-inline-banners.png` | `1582:9355` | https://www.figma.com/api/mcp/asset/89bbe246-e550-4505-9ff1-7304b9afbb74 | `edge-cases-trees/row-5-inline-banners.json` |
| `row-m-missing-scenarios.png` | `1586:9344` | https://www.figma.com/api/mcp/asset/a99e1181-a5c6-4745-a65e-afe83fdd0a7f | `edge-cases-trees/row-m-missing-scenarios.json` |

### Per-surface captures (26 surfaces)

Tree JSONs are embedded in each row's `*-trees/row-*.json`; per-surface tree extraction
(splitting one row JSON into 5 per-phone JSONs) is a follow-up task — the row-level JSON
already contains every surface's full subtree under its `<frame id>` element.

| # | Filename | Node ID | Screenshot URL |
|---|---|---|---|
| 1.1 | `row-1-1-delete-single-file.png` | `1578:8780` | https://www.figma.com/api/mcp/asset/52a95ba7-ff67-463c-b065-85f17ff90559 |
| 1.2 | `row-1-2-delete-batch-4.png` | `1578:8853` | https://www.figma.com/api/mcp/asset/60b62544-acd8-43e9-aa99-c0dbeb19617d |
| 1.3 | `row-1-3-storage-full.png` | `1578:8931` | https://www.figma.com/api/mcp/asset/b0ce1421-914e-407e-8ae9-4b884eae5715 |
| 1.4 | `row-1-4-name-collision.png` | `1578:8989` | https://www.figma.com/api/mcp/asset/16296b55-93cd-418f-b405-64b89da40bf3 |
| 1.5 | `row-1-5-clear-cache.png` | `1578:9048` | https://www.figma.com/api/mcp/asset/8ce17ba1-6c8a-4bb0-a489-5ca380e91fe7 |
| 2.1 | `row-2-1-conflict-resolution.png` | `1581:9023` | https://www.figma.com/api/mcp/asset/38fec38c-5ba5-4c0b-9c34-4b1568b2ed03 |
| 2.2 | `row-2-2-local-file-missing.png` | `1581:9102` | https://www.figma.com/api/mcp/asset/977301b6-2cde-4283-9f80-1c7bcbe7cb37 |
| 2.3 | `row-2-3-forgot-passphrase.png` | `1581:9170` | https://www.figma.com/api/mcp/asset/a6590bff-31ae-4897-9047-6e54a3896e07 |
| 2.4 | `row-2-4-lost-passphrase-confirm.png` | `1581:9216` | https://www.figma.com/api/mcp/asset/32fcb301-b6b8-4510-9e7e-cc39b73d1952 |
| 3.0 | `row-3-snackbar-phone-host.png` | `1582:9216` | https://www.figma.com/api/mcp/asset/6b6c737b-617e-4c4a-8411-c87f9c7b09f6 |
| 3.1 | `row-3-1-snackbar-success.png` | `1582:9243` | https://www.figma.com/api/mcp/asset/04bf9e8c-7b3c-47ec-84f1-4f3c8b66e1f8 |
| 3.2 | `row-3-2-snackbar-info.png` | `1582:9248` | https://www.figma.com/api/mcp/asset/60b8d6d7-2fc7-454e-a528-57c00283640b |
| 3.3 | `row-3-3-snackbar-warning.png` | `1582:9255` | https://www.figma.com/api/mcp/asset/f2f2d088-cb28-4462-9f2d-e0c89fbf55aa |
| 3.4 | `row-3-4-snackbar-error-retry.png` | `1582:9260` | https://www.figma.com/api/mcp/asset/e06c6b89-b539-4d5d-84cc-3c2f881a9e6d |
| 3.5 | `row-3-5-snackbar-undo.png` | `1582:9265` | https://www.figma.com/api/mcp/asset/3fc7f40e-85b2-4e29-8838-8561a54fef26 |
| 4.1 | `row-4-1-push-sync-progress.png` | `1582:9300` | https://www.figma.com/api/mcp/asset/2b10e055-0f84-4811-93ee-c1bdbac8f9c5 |
| 4.2 | `row-4-2-push-sync-complete.png` | `1582:9316` | https://www.figma.com/api/mcp/asset/0b3aea40-10e9-4adf-b4a7-da3b9f82afd4 |
| 4.3 | `row-4-3-push-sync-failed.png` | `1582:9327` | https://www.figma.com/api/mcp/asset/6f3bd048-38cb-4f87-a5c4-9a206f087be6 |
| 4.4 | `row-4-4-push-conflict-detected.png` | `1582:9341` | https://www.figma.com/api/mcp/asset/10b9aa36-7f83-4f0f-a111-a313dbb97114 |
| 5.1 | `row-5-1-inline-warning.png` | `1582:9358` | https://www.figma.com/api/mcp/asset/342216bf-722f-41e3-96aa-72bb3ab13500 |
| 5.2 | `row-5-2-inline-info.png` | `1582:9365` | https://www.figma.com/api/mcp/asset/83829379-6785-4e7f-bfb6-6e10e8ad483e |
| 5.3 | `row-5-3-inline-error.png` | `1582:9372` | https://www.figma.com/api/mcp/asset/3ed71040-2638-4a75-b184-8ea2a02c8360 |
| M.1 | `row-m-1-upload-complete.png` | `1586:9347` | https://www.figma.com/api/mcp/asset/a02ff0d2-e5da-41cc-9fc7-f0dea7321a25 |
| M.2 | `row-m-2-link-generated.png` | `1586:9403` | https://www.figma.com/api/mcp/asset/caba3561-c23a-4ba0-8a3f-1470b4225ebb |
| M.3 | `row-m-3-share-qr.png` | `1586:9456` | https://www.figma.com/api/mcp/asset/b9bb5135-44aa-4d16-87f9-55946bd98f6e |
| M.4 | `row-m-4-bulk-delete.png` | `1586:9582` | https://www.figma.com/api/mcp/asset/b8fd9c9f-817e-40ac-8b2a-80214b0d605b |

**Re-capture template** (run from a shell with Figma MCP):

```bash
# Tree JSON (raw XML output):
mcp__figma__get_metadata(nodeId="1578:8780", fileKey="p3GmbWG5ZFgHFM4BzXHzCw") \
  > docs/design-cache/edge-cases-trees/row-1-1-delete-single-file.json

# PNG:
URL=$(mcp__figma__get_screenshot nodeId=... | jq -r .image_url)
curl -o docs/design-cache/edge-cases-screenshots/row-1-1-delete-single-file.png "$URL"
```

**Note on M.5** — Offline retry / push-notification surface is implied in the cache but
shares its node with Row 4.3 (`1582:9327`) — no distinct ID exists, so no separate capture.
