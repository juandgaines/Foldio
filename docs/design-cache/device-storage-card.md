# Device Storage Card — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Node: `2730:14321` (device-storage sub-card, inside the Settings Storage section)
> Clear-cache sibling row: `1658:10511` (documented in `settings-redesign.md`)
> Spec: `docs/spec-sections/009-storage-management-spec.md`
> Date: 2026-06-16
> Cache Status: FRESH — authored from team-lead Figma capture
> Source artifact: `docs/design-cache/figma-raw/device-storage-card-2730-14321.txt`
>
> **Dark mode only.** `get_variable_defs` empty → raw hex mapped to nearest Foldio token.
> **DS source of truth:** related to `storage-card` (828:294) / `FoldioStorageBreakdownCard` (Figma 2235:13979). Cross-check `ds-components-inventory.md`.

---

## Screenshot (proof)

| Component | Screenshot |
|---|---|
| Device storage card (header + segmented bar + 4-row legend) | `screenshots/device-storage-card-2730-14321.png` |

> Verify: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2730-14321

---

## Card container

- `Column`, `gap 12dp`, items start, padding `px 16 / py 14`, width 358dp.
- Sits inside the Storage card from `settings-redesign.md` (so its own bg matches the card `surface #1a1a1f`; the spec frame does not redeclare a bg — inherit the parent card).

## Header (Row, gap 12dp, center)

- Leading icon: Material Symbols **`storage`**, 22dp, tint `#a8a8b3`, in a 24dp-tall centered box.
- Text column (gap 2dp):
  - "Device storage" — Inter SemiBold 13sp, `#f2f2f4` (→ `onSurface`).
  - "Physical storage on this device" — Inter Regular 11sp, `#7c7c84` (→ `onSurfaceVariant`, MINOR drift; token is `#8E8E9A`).

## Title line

- "43.1 GB of 128 GB used" — Inter SemiBold 14sp, `#f2f2f4` (`onSurface`), full width.

## Segmented bar (`segbar`)

- Track: `#2a2a32` (→ `colorScheme.outline` / `extended.outlineSubtle`), height **8dp**, radius **4dp**, full width, `clip`.
- Segments laid left→right with **2dp gap** between filled segments; widths **proportional to bytes**.
- The **"Free"** remainder is rendered as the **bare track** (`#2a2a32`) — it is NOT a filled segment.

| Segment | Bar fill (raw) | Foldio token | Example width |
|---|---|---|---|
| Other apps | `#64748b` slate | `extended.fileKindVersionHistory` (`#64748B` — **exact**) | w 96 (proportional) |
| Foldio | `#4f8ef7` blue | `colorScheme.primary` (**exact**) | w 11 |
| Foldio cache | `#f5a623` amber | `extended.warning` (`FoldioWarning #F5A623` — **exact**) | w 5 |
| Free (remainder) | `#2a2a32` (track) | `colorScheme.outline` / `extended.outlineSubtle` | flex-1 |

## Legend (Column, gap 10dp)

Each legend row = `Row`, `gap 8dp`, `h 20dp`, center:
- dot: 8dp, radius 2dp (rounded square, not a circle).
- label: Inter Regular 13sp, `#f2f2f4` (`onSurface`), `weight(1f)`.
- value: Inter SemiBold 13sp, `#f2f2f4` (`onSurface`), end-aligned.

| Dot (raw) | Label | Value | Foldio token for dot |
|---|---|---|---|
| `#64748b` | Other apps | 38.1 GB | `extended.fileKindVersionHistory` (exact) |
| `#4f8ef7` | Foldio | 4.2 GB | `colorScheme.primary` (exact) |
| `#f5a623` | Foldio cache | 820 MB | `extended.warning` (exact) |
| `#5b5b66` | Free | 84.9 GB | **NEW — no token.** See FLAG-3. |

**Important:** the **Free legend dot is `#5b5b66`** even though the bar's Free remainder is the `#2a2a32` track. Two different greys by design — match both exactly.

---

## Color token map (summary)

| Raw hex | Role | Foldio token | Match |
|---|---|---|---|
| `#64748b` | Other apps (bar + dot) | `extended.fileKindVersionHistory` | ✅ exact |
| `#4f8ef7` | Foldio (bar + dot) | `colorScheme.primary` | ✅ exact |
| `#f5a623` | Foldio cache (bar + dot) | `extended.warning` | ✅ exact |
| `#5b5b66` | Free legend dot | — | **NEW (FLAG-3)** |
| `#2a2a32` | segbar track / Free remainder | `colorScheme.outline` / `extended.outlineSubtle` | ✅ exact |
| `#f2f2f4` | primary text | `colorScheme.onSurface` | ✅ (rounding of `#F2F2F7`) |
| `#7c7c84` | header subtitle | `colorScheme.onSurfaceVariant` | ~ MINOR drift (token `#8E8E9A`) |
| `#a8a8b3` | header icon tint | — | NEW (see settings FLAG-2) |

---

## Deviation flags

- **FLAG-3 — "Free" legend dot `#5b5b66` has no token.** It's a neutral grey distinct from both `outline` (`#2A2A32`) and `offline` (`#6B7280`). Recommend mapping to `colorScheme.onSurfaceVariant` (`#8E8E9A`, brighter) **or** adding an extended `storageFree` token. Designer decision — see summary OPEN-ITEM-B.
- The three filled-segment colors (`#64748b`, `#4f8ef7`, `#f5a623`) all map **exactly** to existing tokens — **no new color tokens needed for the bar itself.** Only the Free dot is genuinely new.
- Extended tokens used here (`warning`, `fileKindVersionHistory`, `outlineSubtle`) are currently **dark-only** in `FoldioColors.kt` (light = dark fallback per `feedback_dark_only_this_iteration`). If this card must render in light mode, those need Figma light values — see the existing `extended-colors-pending-task.md`.
