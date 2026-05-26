# W5a Sync-Row v2 — Visual Audit

> **Scope:** rebuilt Sync rows / chips / footer on `feature/w5a-failed-transfers`, audited against
> `docs/design-cache/sync-rows-spec.md` (the contract) + Figma DS `file-list-item · v2` `1375:8169`
> and sync section `1444:8111` (phone-A `1444:8115`, phone-D `1444:8385`), fileKey `p3GmbWG5ZFgHFM4BzXHzCw`.
> **Date:** 2026-05-26. **Verdict source:** rendered goldens under
> `androidApp/src/screenshotTestDebug/reference/.../SyncScreenshotsKt/`.
>
> **Confidence note:** the Figma MCP tools were NOT callable in this session, so the Figma leg is the
> same-day cached screenshots in `docs/design-cache/sync-screenshots/` (phone-A, phone-D) plus the spec,
> which was authored straight from live Figma earlier today (2026-05-26). Cache is same-day fresh →
> **REDUCED CONFIDENCE only on whether Figma moved in the last few hours; treated as authoritative.**
> No live `android layout`/device capture leg — this is a golden-vs-Figma audit, not a 5-phase device diff.

## Verdict: PASS WITH BLOCKERS

Card geometry, leading icon, transferring trailing, progress bar, chip row, and pill chrome all match.
**Three BLOCKING findings** (one of them the pill-number bug the team-lead flagged) and several
non-blocking polish items. The two dev-flagged deferrals are both **acceptable**.

---

## RULING 1 — Pill number semantics (the flagged bug): the golden is WRONG

**The first pill number is the in-progress / "Transferring" count, NOT `doneCount`.**

Proof from the Figma phone-A frame (`docs/design-cache/sync-screenshots/phone-A-active-sync.png`):

| Signal in phone-A | Value |
|---|---|
| `All` chip | **5** |
| `Transferring` chip | **2** |
| `Queued` chip | 0 |
| Section header | `Transferring · 2 items` |
| Both visible rows' progress | 49% and 22% — **neither is complete** |
| Pill copy | **`Syncing 2 of 5 items`** |

If the first number were `doneCount`, it would read `Syncing 0 of 5` in phone-A, because nothing has
finished (both rows are mid-flight). It reads **2**, which equals the Transferring/active count, and the
second number **5** equals the All/total-tracked count.

- **Correct binding:** `Syncing {activeCount} of {totalCount} items`
  where `activeCount` = number currently transferring (the "Transferring" bucket) and
  `totalCount` = total items being tracked this session (the "All" bucket).
- The golden `SyncActiveTransfersDarkPreview` renders **`Syncing 0 of 2 items`** → first arg bound to
  `doneCount` (0 done) and second to the transferring count (2). **Both args are wrong**: should read
  **`Syncing 2 of 2 items`** for that 2-transferring/2-total fixture (or `2 of 5` against the Figma
  fixture which also has queued/conflict items rolled into All).
- The spec §9 label `{done}` is a **misnomer in the spec** — the proof frame it cites disproves a
  literal "done" reading. Treat `{done}` as `{active}`. I will footnote this in the spec so the next dev
  doesn't re-derive the wrong binding.

**Severity: BLOCKING (MAJOR).** Owner: **presentation-dev** — fix the VM→pill arg mapping
(`active/transferring count`, not `doneCount`) and update the preview fixture so the golden reads
`Syncing 2 of 2 items`. The failures-pill copy `{done} of {total} done · {failed} failed` (phone-D
"3 of 5 done · 2 failed") is a *different* string and IS a genuine done-count — leave that one.

---

## RULING 2 — Dev-flagged deferrals: BOTH ACCEPTABLE

### (a) Conflict row not built — ACCEPTABLE deferral
No conflict feed exists yet (W5a-4). The spec §5a conflict row (amber Resolve pill + amber conflict
badge) has no data source on this branch. Deferring is correct — do **not** synthesize a fake conflict
feed to satisfy the audit. **Non-blocking.** Track as the W5a-4 follow-up. The Conflicts chip + amber
attention dot must still render (they're driven by a count, not the row) — see Finding 6.

### (b) Failed section header uses `FoldioListSectionHeader` + a separate Retry-all/Clear-all row — ACCEPTABLE deferral, but flagged as a MINOR deviation
Figma phone-D draws the Failed header **inline**: a red 7dp dot + "Failed" title on the left, and
`Retry all` (blue) + `Clear all` (red) **right-aligned on the same line** (spec §8b). The golden instead
renders the standard `FoldioListSectionHeader` ("FAILED · N items") and then a **separate left-aligned
row** with `Retry all` / `Clear all` beneath it.

This is a real composition deviation from §8b (wrong alignment, missing colored dot, extra row), but it
is **functionally complete** (both actions present and correctly colored: Retry-all blue, Clear-all red)
and reusing the existing DS section-header atom is a reasonable interim. **Acceptable as a deferral,
non-blocking**, provided a follow-up rebuilds the inline action header. Owner when picked up:
**presentation-dev**. Same applies to the Conflicts header (`Resolve all` inline) once Conflicts ships.

---

## Findings by severity

### BLOCKING

| # | Finding | Spec ref | Owner |
|---|---|---|---|
| 1 | **Pill first number bound to `doneCount`** → renders `Syncing 0 of 2`, should be `Syncing 2 of 2` (active of total). See Ruling 1. | §9 | presentation-dev |
| 2 | **Failed row renders the ENTIRE row red** (filename + folder + size + reason all `error` color). Figma phone-D shows filename **white `onSurface`**, metadata **gray `onSurfaceVariant`** — only the badge + section dot are red. Failed rows are not meant to be a wall of red text. | §3 (title=`onSurface`, meta=`onSurfaceVariant`; only *conflict* meta is amber), §5b | presentation-dev |
| 3 | **Failed-row metadata format is inconsistent / drops folder+size.** `SyncFailedDarkPreview` correctly shows `Videos · 3.3 GB · File is too l…` but `SyncTransferringAndFailedDarkPreview` shows only `Upload failed integrity check…` (no `{folder} · {size} ·` prefix). Spec §3/§5b require `{folderName} · {size} · {failureReason}` on every failed row. The combined-preview fixture is missing the folder+size segments. | §3, §5b | presentation-dev |

### NON-BLOCKING (MINOR polish)

| # | Finding | Spec ref | Owner |
|---|---|---|---|
| 4 | **Video file-type icon renders PURPLE, not RED.** Figma phone-A/phone-D draw video (`screen_recording.mp4`, `raw_footage_4k.mp4`, `demo_clip.mov`) with a **red** square (`rgba(242,77,77,0.18)` bg, red `videocam` glyph). All goldens render video with a **purple** square. File-type→color map is wrong for the video category. | §2 (video = red @ 0.18) | presentation-dev |
| 5 | **Failed-row Retry "chip" reads as a flat blue/text button, not the outlined 67×28 chip** (1dp `rgba(255,255,255,0.14)` border, `↻` + `Retry` in `onSurface` white). Goldens show `Retry` with no visible outline border and white-ish color — close, but the bordered-chip affordance from §5b isn't clearly rendered. Verify the border + 67×28 sizing land. | §5b.1 | presentation-dev |
| 6 | **Confirm Conflicts/Failed attention dots fire on count>0.** Goldens shown all have Conflicts=0/Failed=0 (no dot expected ✓), but no golden exercises the dot-present case on the *chip*. Add a fixture with Conflicts≥1 + Failed≥1 to prove the amber/red 6dp dots render on the chips per §7c (phone-A/phone-D both show them). | §7c | presentation-dev |
| 7 | **Failed section header deviation** (Ruling 2b) — inline colored-dot header with right-aligned `Retry all`/`Clear all` not yet built; using DS section header + separate links row. | §8b | presentation-dev (follow-up) |

### MATCHES (no action)

- Card: 72dp rounded card, `surfaceContainer` bg, 12dp radius, 8dp inter-row gap, 16/12 padding — ✓.
- Leading icon: 48dp box / 22dp glyph, image = blue @0.18 with `image` glyph — ✓ (video color is the
  only icon miss, Finding 4).
- Transferring trailing: blue 20dp sync badge (upload glyph) as status + 24dp `×` cancel — ✓.
- Progress bar: 3dp, primary fill, track dim, flush to card bottom, full width — ✓ (49%/22%/63% widths
  read correctly).
- Failed trailing: red 20dp error badge + Retry, **no per-row ×** — ✓ (modulo Finding 5 border polish).
- Chip row: `All · Transferring · Queued · Conflicts · Failed`, count on **every** chip incl. 0,
  selected = blue fill + dark text, unselected = outlined + `onSurfaceVariant` — ✓.
- Metadata format `{folder} · {size} · {tail}` with `" · "` separator, percent no-decimals — ✓ on
  transferring rows; folder names plumbed correctly (Design / Recordings / Archives). The §0/§10 "biggest
  plumbing gap" (parent folder name) is **resolved** — good.
- Footer pill: 44dp / radius 22 chrome, leading badge + label + `›` chevron, hidden when idle — ✓
  (copy args are the only pill miss, Ruling 1).

---

## Required follow-up before merge
1. **Finding 1** (pill args) — BLOCKING.
2. **Finding 2** (failed row all-red) — BLOCKING.
3. **Finding 3** (failed metadata drops folder+size in combined fixture) — BLOCKING.

Findings 4–7 are non-blocking and may ship as fast-follows, but 4 (video=red) and 6 (dot fixture) are
cheap and worth folding into the same fix pass. Re-render the three affected goldens after the fix and
re-attach. No conflict-row work required this branch (Ruling 2a).
