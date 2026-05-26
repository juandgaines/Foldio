# Sync Tab — Row / Chip / Footer Implementation Spec

> **Purpose:** the live Sync tab implementation deviates badly from the design (bare rows, no card,
> sparse metadata, missing affordances). This is an EXACT, unambiguous spec so devs stop guessing.
> Read straight from Figma `p3GmbWG5ZFgHFM4BzXHzCw` on 2026-05-26.
>
> **Dark mode only** (per project iteration). All hex values below are the literal Figma values.
> Devs MUST bind to the semantic `ColorScheme.extended.*` / `MaterialTheme.colorScheme.*` token,
> not the raw hex — the hex is given so you can confirm the right token resolves to it.
>
> **Source nodes (re-fetch via MCP if stale):**
> - DS atom `file-list-item · v2` — `1375:8169`
> - Phone A · Active sync (Transferring) — `1444:8115` (`docs/design-cache/sync-screenshots/phone-A-active-sync.png`)
> - Phone D · Failures · needs action (Conflicts + Failed) — `1444:8385` (`phone-D-failures-needs-action.png`)
> - `get_variable_defs` on all of the above returns `{}` — the section binds no variables directly;
>   tokenisation is the dev's job (mapping table below).

---

## 0. CRITICAL semantic answer — what is the first metadata segment?

**The first segment is the parent FOLDER NAME, not a file-type category.**

Proof from the live frames:

| File | First segment | File type |
|---|---|---|
| `banner_final.png` | **Design** | image |
| `screen_recording.mp4` | **Recordings** | video |
| `raw_footage_4k.mp4` | **Videos** | video |
| `backup_2024.zip` (DS atom default) | **Archives** | archive |
| `interview.mp3` (DS atom default) | **Recordings** | audio |

Two videos (`screen_recording.mp4` → "Recordings", `raw_footage_4k.mp4` → "Videos") carry **different** first
segments, which is only possible if the segment is the containing folder name, not a derived file-type label.
The colored leading icon (blue square + image glyph, red square + videocam glyph) is what conveys file type —
not the text. **Devs must plumb the parent folder name** into the metadata line. Flag below in §10 if not
available in the current Sync item model.

Metadata format string (literal): `"{folderName} · {size} · {tail}"` where `tail` varies by row state (§3).

---

## 1. Card container

Each row is an **individual rounded card** (NOT a grouped container, NOT a bare row). Cards are siblings in
a vertical list with gap between them.

| Property | Value | Token mapping |
|---|---|---|
| Background | `#1a1a1f` | `colorScheme.surfaceContainer` (a touch lighter than page bg `#0a0a0e` = `background`) |
| Corner radius | **12dp** | `FoldioTheme.shapes` medium row shape (12dp) |
| Height | **72dp** fixed | — |
| Width | fill (`w-full`) | — |
| Border | none | — |
| Elevation/shadow | none on the card itself | — |
| Inner padding (simple row) | **16dp horizontal, 12dp vertical** (`px-16 py-12`) | — |
| Inter-row gap | **8dp** (the body container is `flex flex-col gap-8`) | — |
| Body region padding | the scroll body has `pt-8` top, and section heads + rows are inset by their own `px-16` | — |

**Rows with a trailing sibling action (Transferring × cancel, Failed Retry) wrap two boxes:**
an OUTER card (`#1a1a1f`, radius 12, `pr-16`, NO left/vertical padding) containing
(a) the INNER `file-list-item · v2` (`flex-1`, its own `px-16 py-12`) and (b) the sibling affordance.
See §4 / §5 for the exact nesting. The progress bar (§6) is positioned absolutely against the OUTER card.

---

## 2. Leading icon (file-type square)

| Property | Value | Token |
|---|---|---|
| Size | **48dp × 48dp** | — |
| Corner radius | **10dp** | thumbnail/icon shape |
| Inner glyph size | **22dp** | — |
| Image type bg | `rgba(79,142,247,0.18)` (blue @ 18%) | `primary` @ 0.18 alpha |
| Image type glyph | `image` (Material) blue tint | `primary` |
| Video type bg | `rgba(242,77,77,0.18)` (red @ 18%) | derive: video category red @ 0.18 |
| Video type glyph | `videocam` (Material) red tint | video category red |

Color maps to **file type** (extension category), consistent with the existing `FileTypeIcon` color logic.

> **DEVIATION — existing `FileTypeIcon` is 40dp / 24dp glyph; Figma is 48dp / 22dp glyph.**
> `composeApp/.../core/designsystem/components/FileTypeIcon.kt` hardcodes `.size(40.dp)` + `.size(24.dp)`.
> The Sync rows need 48dp box / 22dp glyph. Either (a) make `FileTypeIcon` size-parameterised
> (`size: Dp = 40.dp`, glyph derived) and pass 48dp here, or (b) add a `large` variant. Do NOT ship 40dp.
> Corner radius must be 10dp (confirm `thumbnailShape` resolves to 10dp; spec says 10).

---

## 3. Title + metadata line (text column)

The text column is `flex-1`, `flex-col`, **gap 2dp**, ellipsis-clipped, single line each.

| Element | Font | Size | Weight | Color (hex) | Token |
|---|---|---|---|---|---|
| Title (filename) | JetBrains Mono | **14sp** | Medium | `#f2f2f7` | `onSurface` |
| Metadata | JetBrains Mono | **12sp** | Regular | `#8e8e9a` (default) | `onSurfaceVariant` |
| Metadata (conflict row) | JetBrains Mono | 12sp | Regular | `#f5a623` (amber) | `extended.warning` / conflict |

Both lines ellipsis-truncate (`overflow-hidden text-ellipsis whitespace-nowrap w-full`).

**Metadata tail (third segment) by row state — EXACT strings:**

| Row state | Metadata line example | Tail semantics |
|---|---|---|
| Transferring (uploading) | `Design · 2.1 MB · 49%` | live progress **percent** integer + `%` |
| Transferring (uploading) | `Recordings · 84 MB · 22%` | same |
| Conflict | `Design · 2.1 MB · Deleted elsewhere` | conflict reason text (amber) |
| Failed | `Videos · 3.4 GB · Upload failed` | failure reason text |

Format: `"{folderName} · {humanSize} · {tail}"`. Separator is `" · "` (space-middot-space, U+00B7).
Size is human-readable (`2.1 MB`, `84 MB`, `3.4 GB`, `1.2 GB`). Percent has no decimals.

---

## 4. Trailing affordances — Transferring (Uploading) row

Two distinct trailing elements, in this order (left→right after the text column):

### 4a. Blue circular sync badge — STATUS, not an action
This is the `sync-badge` (`1001:472`) instance, **state = Uploading**. It is a **status indicator** showing
"this item is uploading" — NOT a pause button. Do not wire a tap handler that pauses.

| Property | Value | Token |
|---|---|---|
| Size | **20dp** | — |
| Corner radius | 10dp | (fully-rounded-ish on 20dp box) |
| Background | `#4f8ef7` (blue) | `primary` |
| Glyph | `upload` Material icon, **12dp** | — |
| Glyph tint | white-ish on blue | `onPrimary` |

(For a generic in-progress sync it would be `Syncing` state = `sync` glyph, same blue. Sync tab transfers
are uploads, so `upload` glyph.)

### 4b. "×" cancel button — ACTION (cancel this transfer)
Separate sibling of the inner file-list-item, inside the outer card, after it.

| Property | Value | Token |
|---|---|---|
| Tap target | **24dp × 24dp** | — |
| Glyph | `×` (multiply sign) 18sp, Inter Medium | use `Icons.Default.Close` or `×` char |
| Color | `#8e8e9a` | `onSurfaceVariant` |
| Action | cancels/aborts the in-flight transfer | wire `onCancel(itemId)` |

Outer card has `pr-16` so the × sits 16dp from the right edge. There is NO per-row gap token between badge
and ×; the inner item ends, then a 24dp × box follows (outer card is `flex items-center`).

---

## 5. Trailing affordances — Failed / Conflict rows

### 5a. Conflict row (amber)
Inner `file-list-item · v2` (single card, `px-16 py-12`, radius 12, no outer wrapper). Trailing order:

1. **Resolve pill** (per-row action button):
   | Property | Value | Token |
   |---|---|---|
   | Background | `rgba(245,166,35,0.10)` | conflict/warning container @ 0.10 |
   | Border | 1dp `rgba(245,166,35,0.40)` | conflict outline @ 0.40 |
   | Corner radius | **10dp** | — |
   | Padding | `px-10 py-6` | — |
   | Text | `Resolve` — Inter Medium 12sp `#f5a623` | `extended.warning` |
   | Action | open conflict-resolution flow | `onResolve(itemId)` |
2. **Conflict sync badge** — `sync-badge` state=Conflict:
   | Property | Value | Token |
   |---|---|---|
   | Size | 20dp, radius 10 | — |
   | Background | `#f5a623` (amber) | `extended.warning` (NOT red) |
   | Glyph | `error` Material 12dp | — |

### 5b. Failed row (red)
Outer card wrapper (`#1a1a1f`, radius 12, `pr-16`, `gap-8`) containing inner `file-list-item · v2`
(`flex-1`, `px-16 py-12`) then two siblings:

1. **Retry button** (outlined chip):
   | Property | Value | Token |
   |---|---|---|
   | Width | **67dp**, height **28dp** | — |
   | Border | 1dp `rgba(255,255,255,0.14)` | outline subtle |
   | Corner radius | **10dp** | — |
   | Padding | `px-10`, internal `gap-4` | — |
   | Glyph | `↻` (refresh) Inter Semi Bold 12sp `#f2f2f7` | `Icons.Default.Refresh`, `onSurface` |
   | Label | `Retry` — Inter Medium 12sp `#f2f2f7` | `onSurface` |
   | Action | retry this transfer | `onRetry(itemId)` |
2. **Error sync badge** — `sync-badge` state=Error:
   | Property | Value | Token |
   |---|---|---|
   | Size | 20dp, radius 10 | — |
   | Background | `#ff5a5a` (red) | `extended.error` / `error` |
   | Glyph | `error` Material 12dp | — |

> **No per-row clear "×" on the Failed row.** Clearing failed items is a section-level action
> ("Clear all", §7b), not per-row. Do not add a per-row × to Failed rows.

---

## 6. Progress bar (Transferring rows only)

A thin determinate bar pinned to the **bottom edge of the OUTER card**, full card width, inset to the left edge.

| Property | Value | Token |
|---|---|---|
| Height | **3dp** | — |
| Position | absolute, `left=0`, `top=69` (i.e. bottom 3dp of the 72dp card) | bottom-aligned, flush to card bottom |
| Width | full card width (`390` in mock = `w-full`) | — |
| Track color | `#2a2a32` | `surfaceVariant` / outline-dim |
| Fill color | `#4f8ef7` (blue) | `primary` |
| Fill width | proportional to percent (e.g. 49% → ~191/390, 22% → ~86/390) | bind to progress 0..1 |
| Corner radius | 0 (square ends, clipped by card's `overflow-clip`) | — |

The bar is **inside the card's clip region**, flush to the bottom edge — it visually reads as a bottom border
that fills. It is NOT inset with padding; it spans the full card width. Conflict and Failed rows have **no**
progress bar.

---

## 7. Chip row (status filter chips)

Horizontal row, **height 44dp**, `px-16`, **gap 8dp** between chips, single line (scrollable/overflow).
Figma node names it `chip-row · TODO scope-chips Kind=Status` — i.e. devs should build this as a Status
variant of scope-chips.

**Every chip shows a count badge, including zero.** Order: `All · Transferring · Queued · Conflicts · Failed`.

### 7a. Chip anatomy
| Property | Value | Token |
|---|---|---|
| Height | **32dp** | — |
| Corner radius | **16dp** (pill) | — |
| Padding | `px-12` | — |
| Internal gap (label↔count) | **6dp** | — |
| Label font | Inter Medium **12sp** | — |
| Count font | JetBrains Mono Medium **11sp**, opacity 0.75 | — |

### 7b. Selected vs unselected
| State | Background | Label color | Count color |
|---|---|---|---|
| **Selected** (e.g. "All") | `#4f8ef7` (blue fill) | `#0a0a0e` (near-black on blue) | `#0a0a0e` @ 0.75 opacity |
| **Unselected** | transparent + 1dp border `rgba(255,255,255,0.14)` | `#8e8e9a` | `#8e8e9a` @ 0.75 opacity |

Tokens: selected bg = `primary`, selected text = `onPrimary`; unselected border = outline-subtle,
unselected text = `onSurfaceVariant`.

### 7c. Count badge + attention dot
- The count is plain text (`5`, `2`, `0`, `1`) — shown on **every** chip even when `0`.
- **Conflicts** chip carries an **amber attention dot** when its count > 0:
  | Property | Value | Token |
  |---|---|---|
  | Size | **6dp** | — |
  | Corner radius | 3dp (circle) | — |
  | Color | `#f5a623` (amber) | `extended.warning` |
  | Placement | after the count, `gap-6` | — |
- **Failed** chip carries a **red attention dot** when its count > 0:
  | Color | `#ff5a5a` (red) | `extended.error` |
  | otherwise identical 6dp/3dp dot |

The dot only renders when the corresponding count > 0 (phone-A shows Conflicts=1 amber dot + Failed=2 red dot;
phone-D shows Conflicts=1 amber dot + Failed=2 red dot). Transferring/Queued/All never get a dot.

---

## 8. Section headers (within body)

Two header variants appear (`sect-head`). Height **28dp**, `px-16`, `pt-6 pb-4`, space-between layout.

### 8a. Plain section header (Transferring)
- Left: title `Transferring` — Inter Semi Bold **13sp** `#f2f2f7` (`onSurface`).
- Right: count `2 items` — JetBrains Mono Regular **11sp** `#8e8e9a` (`onSurfaceVariant`).

### 8b. Action section header (Conflicts / Failed)
- Left: a **7dp** rounded (radius 4) **dot** + title, `gap-8`.
  - Conflicts dot: `#f5a623` (amber); Failed dot: `#ff5a5a` (red).
  - Title: Inter Semi Bold 13sp `#f2f2f7`.
- Right: action link(s), Inter Medium **11sp**, `gap-12`:
  - Conflicts → `Resolve all` (`#4f8ef7` = `primary`).
  - Failed → `Retry all` (`#4f8ef7` = `primary`) + `Clear all` (`#ff5a5a` = `error`).

---

## 9. Footer pill (ongoing-operations-pill)

Docked in a `floating-pill-row` (height 60dp, `px-16 py-8`, centered) **above the bottom nav**. The pill is
`flex-1` width within that row.

| Property | Value | Token |
|---|---|---|
| Height | **44dp** | — |
| Corner radius | **22dp** (full pill) | — |
| Background | `#222228` | `surfaceContainerHigh` |
| Border | 1dp `#2a2a32` | outline-dim |
| Shadow | `0px 4px 8px rgba(0,0,0,0.35)` | elevation drop shadow |
| Padding | `px-14 py-10`, internal `gap-10` | — |
| Leading badge | `sync-badge` 20dp (Syncing=blue `#4f8ef7` / HasFailures=red `#ff5a5a`) | `primary` / `error` |
| Label | Inter Medium **14sp** `#f2f2f7`, `flex-1` | `onSurface` |
| Trailing chevron | `›` Inter Medium 14sp `#8e8e9a` | `onSurfaceVariant` |
| Action | tap → expand/open ongoing-operations detail | `onPillClick()` |

**Pill copy by state — EXACT strings:**

| State | Leading badge | Copy | Source |
|---|---|---|---|
| Active sync, no failures | blue (Syncing) | `Syncing 2 of 5 items` → `Syncing {active} of {total} items` | phone-A |
| Has failures | red (Error) | `3 of 5 done · 2 failed` → `{done} of {total} done · {failed} failed` | phone-D |

> **CLARIFICATION (audit 2026-05-26, w5a-rows-audit.md Ruling 1):** in the active-sync copy the first
> number is the **in-progress / Transferring count, NOT a completed count**. Proof: phone-A shows
> `Syncing 2 of 5` while both visible rows are at 49%/22% (nothing done) and the Transferring chip = 2,
> All chip = 5. So bind `{active}` = transferring count, `{total}` = All count. An earlier `{done}` label
> here was a misnomer. The *failures* copy below IS a genuine done count — leave it.

Pill is hidden entirely when nothing is in progress and nothing failed (idle/empty state, phone-E).

---

## 10. Data-availability flags (devs MUST confirm)

| Element | Data needed | Risk |
|---|---|---|
| Metadata segment 1 (folder name) | **parent folder name** per item | Sync item model may only carry `parentId`, not the resolved folder NAME. Needs a join/lookup. **Confirm before coding** — this is the single biggest plumbing gap. |
| Metadata segment 2 (size) | human-readable byte size | likely available (`sizeBytes`) → needs a formatter. |
| Metadata tail — % | live upload/download progress 0..1 | available from the transfer/worker progress flow. |
| Metadata tail — conflict reason | e.g. "Deleted elsewhere" | needs mapping from conflict-kind enum to copy string. |
| Metadata tail — failure reason | e.g. "Upload failed" | map from error/`DataError` to copy. |
| Progress bar fill | same progress 0..1 | same source as the % tail; bind both to one value. |
| Chip counts | counts per status bucket (All/Transferring/Queued/Conflicts/Failed) | derive from the sync queue grouped by status. |
| Attention dots | Conflicts count > 0 → amber; Failed count > 0 → red | from the same counts. |
| Pill copy | `done`, `total`, `failed` integers | from the aggregate sync progress feed. |
| `FileTypeIcon` 48dp | size override | existing atom is 40dp — needs a size param (see §2 deviation). |

---

## 11. Per-element checklist (dev hand-off)

**Card container**
- [ ] Row is an individual 72dp card, radius 12, bg `surfaceContainer` (`#1a1a1f`) — NOT a bare row.
- [ ] Inter-row gap 8dp; body has 8dp top padding.
- [ ] Simple rows: `px-16 py-12` internal padding.
- [ ] Action rows (Transferring/Failed): outer card `pr-16` wraps inner item (`flex-1`, `px-16 py-12`) + sibling affordance.

**Leading icon**
- [ ] 48dp box, 10dp radius, 22dp glyph (NOT the default 40dp `FileTypeIcon`).
- [ ] Color from file TYPE (blue image / red video) at 0.18 bg alpha.

**Text**
- [ ] Title JetBrains Mono Medium 14sp `onSurface`, ellipsis.
- [ ] Metadata JetBrains Mono Regular 12sp `onSurfaceVariant`, ellipsis, gap 2dp under title.
- [ ] Metadata = `{folderName} · {size} · {tail}` with `" · "` separator.
- [ ] Conflict metadata uses amber `#f5a623`.

**Transferring trailing**
- [ ] Blue 20dp sync badge (upload glyph) = STATUS, no tap.
- [ ] 24dp `×` cancel button, `onSurfaceVariant`, wired to cancel.
- [ ] 3dp progress bar flush to card bottom, full width, track `#2a2a32` / fill `primary`.

**Conflict trailing**
- [ ] Amber Resolve pill (10dp radius, 0.10 bg / 0.40 border, 12sp amber text).
- [ ] Amber 20dp conflict badge.

**Failed trailing**
- [ ] Outlined Retry chip (67×28dp, 10dp radius, `↻` + `Retry`, `onSurface`).
- [ ] Red 20dp error badge.
- [ ] NO per-row × on Failed.

**Chip row**
- [ ] 5 chips: All / Transferring / Queued / Conflicts / Failed, height 32, radius 16, `px-12`, gap 8.
- [ ] Count badge on EVERY chip incl. 0 (JetBrains Mono 11sp, opacity 0.75).
- [ ] Selected = blue fill + `onPrimary` text; unselected = transparent + outline border + `onSurfaceVariant`.
- [ ] Conflicts amber 6dp dot when count>0; Failed red 6dp dot when count>0.

**Section headers**
- [ ] Plain (Transferring): title 13sp Semi Bold + `N items` 11sp right.
- [ ] Action (Conflicts/Failed): colored 7dp dot + title + right-aligned action links (Resolve all / Retry all + Clear all).

**Footer pill**
- [ ] 44dp / radius 22 / bg `#222228` / 1dp `#2a2a32` border / drop shadow.
- [ ] Badge (blue Syncing / red Error) + 14sp label + `›` chevron.
- [ ] Copy: `Syncing {done} of {total} items` OR `{done} of {total} done · {failed} failed`.
- [ ] Hidden when idle.
