# W5a Durable-Feed Visual Audit — Queued + restored-Failed

> **Auditor:** designer (Phase 6) · **Date:** 2026-05-26
> **Scope:** new durable-feed states — **Queued** (chip selected, queued rows) and **restored Failed**
> (failed rows rebuilt after process restart). Re-verify Active-transfers + Transferring-and-Failed
> unchanged-good.
>
> **Sources of truth:**
> - Spec: `docs/design-cache/sync-rows-spec.md`
> - Figma sync section `1444:8111`, DS atom `file-list-item · v2` `1375:8169`, fileKey `p3GmbWG5ZFgHFM4BzXHzCw`
> - Canonical Queued Figma frame: `docs/design-cache/sync-screenshots/phone-C-offline-queued.png` (offline + 3 queued)
> - Canonical Failed Figma frame: `docs/design-cache/sync-screenshots/phone-D-failures-needs-action.png`
>
> **Confidence:** REDUCED on absolute pixel/dp deltas (no device; Figma MCP unavailable this session —
> compared rendered goldens against cached Figma PNG frames, which are the authoritative design proof).
> The two rulings below and the structural findings are HIGH confidence — they are categorical, not metric.

---

## One-line verdict

**FAIL (blocking).** Two CRITICAL copy/structure deviations on the **Queued** golden:
(1) section header reads **TRANSFERRING** but Figma says **Queued**; (2) footer pill shows
**"Syncing 0 of 2 items"** but Figma shows **no pill** in an all-queued state (replaced by an inline banner).
Restored-Failed renders correctly and matches live Failed — **PASS**.

---

## Ruling 1 — Section header for Queued rows

**Intended behavior (Figma `phone-C`):** the header reads **`Queued`** (Inter Semi Bold 13sp, `onSurface`),
with the right-aligned count `3 items` (`{N} items`). It is its **own section** — `Queued`, distinct from
`Transferring`. In `phone-C` there are zero Transferring items and three Queued items, and the single
section header reads `Queued · 3 items`.

**Golden (`SyncQueuedDarkPreview`):** header reads **`TRANSFERRING` · 2 items** while every visible row is a
Queued row (tail = "Queued", Transferring chip count = 0, Queued chip count = 2).

**Verdict: FAIL — CRITICAL (blocking).** A "TRANSFERRING" header over rows that are not transferring is a
semantic lie and contradicts both the Figma frame and §8a of the spec (which scopes the plain header title to
the actual bucket). Queued rows must sit under a **`Queued`** section header. The header title must follow the
bucket the rows belong to, not be hardcoded to "Transferring".

> Owner: **presentation-dev** — the section header title is being hardcoded / derived from the wrong bucket
> in the Sync screen composable. Title should bind to the group's status bucket: `Transferring` →
> `Transferring`, `Queued` → `Queued`, etc. (spec §8a / §8b).

---

## Ruling 2 — Footer pill when everything is Queued (active = 0)

**Intended behavior (Figma `phone-C`):** there is **no footer pill** in an all-queued state. The active-sync
pill (`ongoing-operations-pill`, spec §9) is shown only when something is **actively transferring** or has
**failed**. In `phone-C` (3 queued, 0 transferring, 0 failed) the pill is **absent**; instead an **inline
info banner** at the top reads *"Changes queued and will sync when you reconnect"* (this is the offline/queued
affordance). Spec §9 closing line: *"Pill is hidden entirely when nothing is in progress and nothing failed."*
"In progress" = actively transferring; queued-but-not-started is not "in progress".

**Golden (`SyncQueuedDarkPreview`):** footer pill is present and reads **`Syncing 0 of 2 items`** (active=0,
total=2). Per audit Ruling 1 in the spec (lines 305–309), `{active}` binds to the Transferring count — which
is 0 here — so the pill literally announces "Syncing 0" while nothing is syncing. This is wrong copy AND the
pill should not be visible at all.

**Verdict: FAIL — CRITICAL (blocking).** "Syncing 0 of 2 items" is nonsensical copy (syncing zero) and the
pill should be **hidden** in an all-queued state. Correct behavior:
- Nothing transferring AND nothing failed → **hide the pill**.
- (Optional, only if product wants a queued indicator) an inline banner like Figma's
  *"Changes queued and will sync when you reconnect"* — but that is the **offline** banner; a plain
  online-but-queued state in Figma simply shows no pill. Do **not** synthesize a "Syncing 0 of N" or
  "0 queued"-style pill.

The pill's visibility predicate must be `transferringCount > 0 || failedCount > 0`, NOT
`queuedCount > 0 || transferringCount > 0`.

> Owner: **presentation-dev** — pill visibility predicate in the Sync screen / VM state mapping is including
> queued items in the "in progress" set. Exclude queued from the pill-visibility and from `{active}`.

---

## Other findings on the Queued golden

| # | Finding | Figma intent | Severity | Owner |
|---|---|---|---|---|
| 3 | Queued tail reads **"Queued"** | Figma `phone-C` reads **"Queued to upload"** | MINOR (non-blocking) | presentation-dev — pending spec-analyzer filter; spec §3 table did not enumerate the Queued tail string, so this is a copy gap, not a spec violation. Recommend "Queued to upload" to match Figma. |
| 4 | Queued rows carry an **`×` cancel button** | Figma `phone-C` queued rows have **no ×** — only the gray cloud badge, right-aligned | MAJOR (non-blocking, pending filter) | presentation-dev — Figma shows queued rows are not individually cancellable; the × is a Transferring-row affordance (spec §4b). Either remove the × on queued rows or confirm with product that cancel-while-queued is a deliberate addition (then it needs a Figma backing). Currently code-invented. |
| 5 | Gray cloud status badge (queued) | Figma uses a **gray** cloud-upload glyph badge (not blue) — matches | PASS | — |
| 6 | No progress bar on queued rows | Figma queued rows have no progress bar — matches | PASS | — |
| 7 | Metadata format `{folder} · {size} · {tail}` | `Documents · 4.5 MB · Queued`, `Archives · 256.0 MB · Queued` — format correct (modulo tail string, see #3) | PASS (format) | — |
| 8 | Card container 72dp, radius 12, `surfaceContainer` | Matches Figma card spec §1 | PASS | — |

---

## Restored-Failed audit (`SyncRestoredFailedDarkPreview`)

Compared the restored-Failed golden against the live Failed rendering (`phone-D` Figma frame and the
`SyncTransferringAndFailedDarkPreview` golden's Failed section).

| Element | Restored-Failed golden | Live Failed (Figma `phone-D` / golden) | Verdict |
|---|---|---|---|
| Card container | 72dp rounded card, `surfaceContainer` | identical | PASS |
| Section header | `FAILED · 2 items` + `Retry all` / `Clear all` action links | identical (spec §8b) | PASS |
| Metadata color | gray `onSurfaceVariant` | gray — identical | PASS |
| Leading icon | red video / red PDF type squares | identical type-colored squares | PASS |
| Retry chip | `↻ Retry` outlined chip | identical (spec §5b) | PASS |
| Error badge | red 20dp `error` badge, error glyph | identical | PASS |
| No per-row × | absent (correct — clearing is section-level) | absent | PASS |
| Footer pill | `2 failed` (red Error badge) | matches `{failed} failed` form; Figma `phone-D` uses `3 of 5 done · 2 failed` when there's also progress, here all-failed so `2 failed` is the degenerate-correct form | PASS |

**Verdict: PASS (non-blocking).** Restored-Failed rows render **identically** to live Failed rows — same card,
gray metadata, red error badge, Retry chip, section-level Retry all / Clear all. The durable restore path
produces visually indistinguishable rows from the live failure path, which is exactly the requirement. No
"restored" visual marker is shown, and none is specified — correct.

> Minor note (non-blocking): the failure-reason tails are ellipsis-truncated (`File is too l…`,
> `No internet …`, `Upload f…`). This matches the spec's single-line ellipsis rule (§3) and the live Failed
> rows truncate the same way — not a deviation.

---

## Re-verify unchanged-good

| Golden | Result |
|---|---|
| `SyncActiveTransfersDarkPreview` | PASS — 2 Transferring rows, blue upload badge + ×, 3dp progress bars (49% / 22%), header `TRANSFERRING · 2 items`, pill `Syncing 2 of 2 items` (active=2, correct). Matches Figma `phone-A`. |
| `SyncTransferringAndFailedDarkPreview` | PASS — mixed Transferring (1, with bar + badge + ×) and Failed (1, Retry chip + error badge), pill `Syncing 1 of 2 · 1 failed`. Header per-section correct (`TRANSFERRING · 1 items`, `FAILED · 1 items`). This is the proof that per-section headers CAN render the right title — making the Queued golden's hardcoded "TRANSFERRING" a clear regression. |

> Nit (non-blocking, both pre-existing goldens): "1 items" should read "1 item" (singular). Pluralization
> gap in `{N} items`. Pre-existing, not introduced by this wave — file as a follow-up, do not block.

---

## Blocking summary

| Severity | Count | Items |
|---|---|---|
| CRITICAL (blocking) | 2 | Ruling 1 (Queued header says TRANSFERRING) · Ruling 2 (pill "Syncing 0 of 2" shown in all-queued) |
| MAJOR (non-blocking, pending spec-analyzer filter) | 1 | #4 per-row × on queued rows (not in Figma) |
| MINOR (non-blocking) | 1 | #3 tail "Queued" vs Figma "Queued to upload" |
| PASS | — | restored-Failed parity, queued badge/bar/format, both unchanged-good goldens |

**Phase 6 verdict for the Queued state: FAIL — merge blocked** until Rulings 1 & 2 are fixed by presentation-dev
and the golden is re-rendered. Restored-Failed state: **PASS**.

> Artifact note: this audit compared rendered Compose goldens against cached Figma design-proof PNGs
> (`phone-C`, `phone-D`). No live device and no Figma MCP this session, so a full 5-phase `drift-report.json`
> pixel/structural pipeline was not run — confidence on sub-dp metrics is REDUCED, but the two blocking
> rulings are categorical (wrong header string, pill shown when it must be hidden) and do not depend on the
> pixel pipeline.
