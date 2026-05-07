# Opening Files — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Section: **MVP — File-tap → OS handoff · 2026-04-28** (`2082:13333`)
> Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2082-13333
> Spec: `docs/spec-sections/004-file-preview-spec.md`
> Date: 2026-05-07
> Cache Status: FRESH — captured from revised Figma section frame
>
> **Dark mode only.** Light variants are descoped for this iteration.
>
> **DS source of truth.** All Foldio surfaces use existing DS components; the OS surfaces
> (intent picker, share sheet) are mocked for context only — those are rendered by Android,
> not by Compose. See `docs/design-cache/ds-components-inventory.md`.

---

## Why this section exists

Per the **Foldio Missing 2026-04-28 descope decision**, in-app file preview (image/PDF/video/
audio viewers) was de-scoped from MVP. The MVP behaviour is: tap a file row → if not cached,
show download progress → hand off to the Android Open-with picker. This section captures the
**4 MVP-required state screens** plus the inbound-share sheet:

- B — Downloading-before-handoff
- C — Download failed
- D — Decryption failed
- F — No app available
- G — Share-via-OS share sheet (outbound from Foldio)

Plus the entry surface (A — file list with inline preparing hint) and the OS-rendered intent
picker mock (E).

---

## Section overview screenshot

![Opening Files section overview](./opening-files-screenshots/opening-files-section-overview.png)

Re-capture: `get_screenshot(nodeId="2082:13333", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`

---

## Variable bindings

`get_variable_defs` on `2082:13333` returns `{}` — bindings inherited from DS instances.

| Where used | Token |
|---|---|
| Phone background | `colorScheme.background` |
| Active selection / row press (A) | `colorScheme.surfaceVariant` (rounded-rectangle 2082:13452 highlights row) |
| Download progress bar | `colorScheme.primary` (per `progress-bar` 1546:8774) |
| Cancel CTA on download | per `button` (817:198) variant=Tonal/Secondary |
| Decryption-failed danger icon | `colorScheme.error` |
| No-app info icon | `colorScheme.primary` (info, not error — recoverable state) |
| Inline preparing hint chip | `colorScheme.surfaceVariant` background, `onSurfaceVariant` text + spinner |

---

## Screen-by-screen breakdown

### A — Tap to open · row press + inline preparing hint (`2082:13339`)

The user taps a file row. Visually the tapped row gets a rounded highlight overlay
(`2082:13452` — rounded rectangle behind the second list item) and an **inline preparing hint**
appears docked above the bottom nav (`2082:13453`) showing a 14×14 spinner + "Preparing
contract_v3.pdf…".

**Layout (top → bottom):**
- Status bar (`2082:13342`)
- `app-bar / browse` (1123:1636) instance `2082:13345`
- `breadcrumb` (1110:1606) instance `2082:13358` — "Projects · Assets"
- 5× `file-list-item · v2` (1375:8169) instances at `2082:13370 / :13378 / :13390 / :13404 / :13414`, with the second one (`2082:13378`) press-highlighted via `2082:13452`
- Inline preparing hint (`2082:13453`) — `Frame` 14×14 spinner (`2082:13454`) + text "Preparing contract_v3.pdf…" (`2082:13455`)
- `nav` (1052:763) BottomBar `2082:13426`

**Components used:** `app-bar / browse`, `breadcrumb`, `file-list-item · v2`, `nav`,
custom inline pill (not yet a DS component — see Drift).

![A — tap to open](./opening-files-screenshots/a-tap-to-open.png)

**Cross-spec:** `004-file-preview-spec.md` MVP descope — intermediate hint while caching;
`014-reliability-spec.md` REL-progress.

---

### B — Downloading-before-handoff · cache-miss path (`2082:13457`)

The full-screen download surface that takes over after the row is tapped when the file is not
cached. Header replaces the file browser: a close icon (`2082:13464` — `close` text glyph)
and stacked title `contract_v3.pdf` + subtitle "Preparing for Open with…".

**Layout:**
- Status bar
- Header row (`2082:13463`) — close + title + subtitle
- Body (`2082:13469`):
  - Centred 54×54 cloud-download glyph (`2082:13470`)
  - "Downloading from cloud" title (`2082:13471`)
  - "3.4 MB of 5.0 MB · 67%" detail (`2082:13472`)
  - `progress-bar` (1546:8774) instance `2082:13473` — Determinate variant, 280×6
  - `button` (817:198) instance `2082:13475` — labelled "Cancel", 120×40
- `nav` BottomBar `2082:13477`

**Cross-spec:** `004-file-preview-spec.md` MVP "downloading before handoff"; `014` reliability —
cancel must be reachable.

![B — downloading](./opening-files-screenshots/b-downloading.png)

---

### C — Download failed · DS dialog · Cancel + Retry (`2082:13502`)

The download surface dimmed by a scrim (`2082:13511` rounded-rectangle full-screen overlay)
with a centred `dialog` (820:244) instance `2082:13512` — destructive/error variant. Per the
section subtitle: "DS dialog 820:226" — that node is the destructive variant of the dialog
component. Buttons: **Cancel** + **Retry**.

**Cross-spec:** `004` "If no compatible external app is installed, communicate clearly";
`014-reliability-spec.md` REL-002 retry on failure.

![C — download failed](./opening-files-screenshots/c-download-failed.png)

**Drift flag:** `dialog` (820:244) drift `yes` — verify the destructive/error variant has
icon + 2-button layout matching this mock.

---

### D — Decryption failed / corrupted · custom danger dialog (`2082:13529`)

Notable: this screen does **not** reuse `dialog` (820:244) — it uses a custom danger dialog
frame (`2082:13539`) because the message + single-button layout doesn't match any of the 8
existing dialog variants.

**Layout (custom dialog frame `2082:13539` 340×273):**
- 48×48 error icon container (`2082:13540`) — `error` glyph in red
- Title (`2082:13543`) "Couldn't open file"
- Body (`2082:13544`) "The file is corrupted or was encrypted with a different password. Try signing out and back in if you recently changed it."
- `button` (`2082:13546`) — single full-width primary, 292×48, labelled "OK"

**Cross-spec:** `015-security-spec.md` (passphrase / encryption); `004` failure surface.

![D — decryption failed](./opening-files-screenshots/d-decryption-failed.png)

**Drift flag:** This is a **net-new dialog variant** that the DS does not currently expose.
Either add it as a `dialog` (820:244) variant or document as an exception. Listed under
DSM-pending — block this screen until a DS decision is recorded.

---

### E — Open with · Android system intent picker (mocked, OS renders) (`2082:13549`)

This is a **mock of the Android system intent picker** — Compose does not render this; the
platform does. The mock exists so devs can confirm the trigger is `Intent.createChooser` and
that the file metadata (filename + type + size) appears in the picker header.

**Mocked layout:**
- Drag handle (`2082:13560`) on bottom sheet
- Header (`2082:13561`): "Open with" title + "contract_v3.pdf · PDF document · 5.0 MB" detail
- 6-tile grid (`2082:13564`) of app icons: Adobe Acrobat, Drive PDF, Foxit, Files by Google, Xodo, All apps
- Footer pill chips (`2082:13589`): "Just once" / "Always"

**Cross-spec:** `004-file-preview-spec.md` AC — "tapping unsupported file type with compatible
app installed offers to open in that app"; `010-camera-access-spec.md` is unrelated (camera
flow uses different intents).

![E — intent picker](./opening-files-screenshots/e-intent-picker.png)

---

### F — No app available · OS returned no handler · Play Store fallback (`2082:13595`)

A Foldio-rendered surface (not OS) shown when `resolveActivity` returns null for the file
mime type. Custom info dialog (`2082:13604`).

**Layout (custom info dialog `2082:13604` 340×313):**
- 48×48 info icon container (`2082:13605`) — `info` glyph
- Title (`2082:13608`) "No app to open this"
- Body (`2082:13609`) "No app on this device handles .fbx files. Install one from the Play Store, then try again."
- 2× `button` instances (`2082:13612` — Find on Play Store, `2082:13614` — Cancel) stacked, each 292×48

**Cross-spec:** `004` AC — "tapping unsupported file type when no compatible app is installed
shows a clear explanatory message with no crash or silent failure".

![F — no app available](./opening-files-screenshots/f-no-app-available.png)

**Drift flag:** Same dialog-shape decision as D — this two-button stacked-CTA variant is also
net-new vs the 8 existing `dialog` variants. Bundle with D in the DS update.

---

### G — Share via OS share sheet · outbound from Foldio (`2082:13617`)

Mock of the Android share sheet (`Intent.ACTION_SEND`). Same caveat as E — this is OS-rendered.

**Mocked layout:**
- Drag handle (`2082:13628`)
- File header (`2082:13629`): `picture_as_pdf` icon + "contract_v3.pdf" + "Share file" subtitle
- 6-tile grid (`2082:13635`): WhatsApp, Messenger, Gmail, Drive, Nearby Share, More

**Cross-spec:** `002-file-folder-management-spec.md` share action; `015-security-spec.md` (URI
permission grants must be revoked after share).

![G — share sheet](./opening-files-screenshots/g-share-sheet.png)

---

## States & edge cases captured (summary)

- **A** — Tap-to-open with inline preparing hint (the entry surface)
- **B** — Downloading-before-handoff (cache miss progress)
- **C** — Download failed (DS dialog · Cancel + Retry)
- **D** — Decryption failed / corrupted (custom danger dialog · OK)
- **E** — Open with intent picker (OS-rendered mock)
- **F** — No app available (custom info dialog · Find on Play Store + Cancel)
- **G** — Share via OS share sheet (OS-rendered mock)

**Total drawn surfaces: 7** (4 of which are MVP-required Foldio surfaces, 2 are OS mocks for
context, 1 is the entry list screen).

---

## Drift / blocked-on-DSM flags

| Surface | Component | Drift / blocker |
|---|---|---|
| A — inline preparing hint | Custom 14×14-spinner-plus-text chip | **NOT** a current DS component. Either add as `inline-pill` net-new, or treat as ad-hoc; flag for DS decision |
| C — Download failed dialog | `dialog` (820:244) | Drift `yes` (inventory) — verify destructive variant exists |
| D — Decryption failed | Custom dialog frame `2082:13539` | **Net-new variant** — single-button danger dialog. Add to `dialog` (820:244) variants or document exception |
| F — No app available | Custom dialog frame `2082:13604` | **Net-new variant** — stacked 2-button info dialog. Add to `dialog` variants |
| E + G | OS-rendered, no DS dependency | n/a |
| Body chrome (A) | `app-bar / browse`, `breadcrumb`, `file-list-item · v2`, `nav` | Inherited — drift status per inventory entries |
| B | `progress-bar`, `button` | Drift per inventory; verify Determinate variant + Tonal Cancel button |

**Blocked on DSM:** D + F dialogs need a DS decision before implementation. A's inline pill
should also be a DS decision (minor — could be ad-hoc).

---

## Cross-spec link summary

| Spec | Surfaces |
|---|---|
| `004-file-preview-spec.md` | A, B, C, D, E, F (MVP descope: native preview replaced by OS handoff) |
| `002-file-folder-management-spec.md` | G (share-from-Foldio) |
| `014-reliability-spec.md` | B (cancel reachable), C (retry on failure) |
| `015-security-spec.md` | D (passphrase / decryption), G (URI permission lifecycle) |
| `008-offline-access-spec.md` | A (cached vs uncached row indicator implicit), B (download surface only fires on cache miss) |

---

## Screenshot capture manifest

| Target file | Source nodeId |
|---|---|
| `opening-files-screenshots/opening-files-section-overview.png` | `2082:13333` |
| `opening-files-screenshots/a-tap-to-open.png` | `2082:13339` |
| `opening-files-screenshots/b-downloading.png` | `2082:13457` |
| `opening-files-screenshots/c-download-failed.png` | `2082:13502` |
| `opening-files-screenshots/d-decryption-failed.png` | `2082:13529` |
| `opening-files-screenshots/e-intent-picker.png` | `2082:13549` |
| `opening-files-screenshots/f-no-app-available.png` | `2082:13595` |
| `opening-files-screenshots/g-share-sheet.png` | `2082:13617` |

Re-capture with: `mcp__figma__get_screenshot(nodeId=<id>, fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

> The designer agent in this environment lacks shell access (no `curl`, no `Bash`). Screenshot
> URLs from `mcp__figma__get_screenshot` are listed below — short-lived, treat as secrets.
> A follow-up pass with shell access must `curl -fsSL -o <path> <url>` to materialize PNGs into
> `opening-files-screenshots/`. Tree JSONs are written directly to disk and contain the raw
> `mcp__figma__get_metadata` XML payload as a `metadata_xml` string field.

| Filename | Node ID | Screenshot URL (short-lived) | Tree JSON |
|---|---|---|---|
| `opening-files-section-overview.png` | `2082:13333` | https://www.figma.com/api/mcp/asset/b6cb75e0-12b7-4442-baac-7257064a618f | `opening-files-trees/section-overview.json` |
| `a-tap-to-open.png` | `2082:13339` | https://www.figma.com/api/mcp/asset/e362ebd6-e6f9-4643-ab56-5d368b29b547 | `opening-files-trees/a-tap-to-open.json` |
| `b-downloading.png` | `2082:13457` | https://www.figma.com/api/mcp/asset/f453dbfe-d50c-42f7-947a-5949deaaffcf | `opening-files-trees/b-downloading.json` |
| `c-download-failed.png` | `2082:13502` | https://www.figma.com/api/mcp/asset/9d2faead-96ae-41af-b257-cde3822b141f | `opening-files-trees/c-download-failed.json` |
| `d-decryption-failed.png` | `2082:13529` | https://www.figma.com/api/mcp/asset/1a64c60d-0e7e-4afc-8a81-b99e7ba05068 | `opening-files-trees/d-decryption-failed.json` |
| `e-intent-picker.png` | `2082:13549` | https://www.figma.com/api/mcp/asset/17772f9e-08f5-4342-ab9c-2916531ef0db | `opening-files-trees/e-intent-picker.json` |
| `f-no-app-available.png` | `2082:13595` | https://www.figma.com/api/mcp/asset/4199b363-2007-4342-b121-e91b0ed42c92 | `opening-files-trees/f-no-app-available.json` |
| `g-share-sheet.png` | `2082:13617` | https://www.figma.com/api/mcp/asset/383f21a2-651f-491b-bbe6-27dd5c797339 | `opening-files-trees/g-share-sheet.json` |

**To materialize PNGs (run in shell with internet access):**
```bash
mkdir -p docs/design-cache/opening-files-screenshots
cd docs/design-cache/opening-files-screenshots
curl -fsSL -o opening-files-section-overview.png "https://www.figma.com/api/mcp/asset/b6cb75e0-12b7-4442-baac-7257064a618f"
curl -fsSL -o a-tap-to-open.png "https://www.figma.com/api/mcp/asset/e362ebd6-e6f9-4643-ab56-5d368b29b547"
curl -fsSL -o b-downloading.png "https://www.figma.com/api/mcp/asset/f453dbfe-d50c-42f7-947a-5949deaaffcf"
curl -fsSL -o c-download-failed.png "https://www.figma.com/api/mcp/asset/9d2faead-96ae-41af-b257-cde3822b141f"
curl -fsSL -o d-decryption-failed.png "https://www.figma.com/api/mcp/asset/1a64c60d-0e7e-4afc-8a81-b99e7ba05068"
curl -fsSL -o e-intent-picker.png "https://www.figma.com/api/mcp/asset/17772f9e-08f5-4342-ab9c-2916531ef0db"
curl -fsSL -o f-no-app-available.png "https://www.figma.com/api/mcp/asset/4199b363-2007-4342-b121-e91b0ed42c92"
curl -fsSL -o g-share-sheet.png "https://www.figma.com/api/mcp/asset/383f21a2-651f-491b-bbe6-27dd5c797339"
```
URLs expire — re-run `mcp__figma__get_screenshot(nodeId=<id>)` if any return 404.
