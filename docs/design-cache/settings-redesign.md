# Settings — Design Cache (Redesign)

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Portrait node: `1658:10423` · Landscape (2-col) node: `1658:10551`
> Device-storage sub-card: `2730:14321` (see `device-storage-card.md`)
> Clear-cache row: `1658:10511`
> Spec: `docs/spec-sections/011-user-settings-spec.md` + `015-security-spec.md`
> Date: 2026-06-16
> Cache Status: FRESH — authored from team-lead Figma captures (designer had no Figma MCP this session)
> Source artifacts: `docs/design-cache/figma-raw/settings-portrait-1658-10423.txt`,
> `settings-landscape-1658-10551.txt`
>
> **Dark mode only.** `get_variable_defs` returned EMPTY (no bound tokens) — the raw hex below is mapped to the nearest Foldio token. Several hexes are NEW (do not match `FoldioColors.kt`) — see the deviation flags.
>
> **DS source of truth:** `docs/design-cache/ds-components-inventory.md`. Reuses `toggle` (816:190), `input-field` (819:220), DS row chrome.

---

## Screenshots (proof — authored in Figma)

| Screen | State | Screenshot |
|---|---|---|
| Settings | portrait (single column, all 5 sections) | `screenshots/settings-portrait-1658-10423.png` |
| Settings | landscape (2-column) | `screenshots/settings-landscape-1658-10551.png` |
| Clear-cache row | terminal action row | `screenshots/clear-cache-row-1658-10511.png` |

> Verify: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1658-10423

---

## Color tokens (raw hex → Foldio token)

Cross-checked against `composeApp/.../core/designsystem/theme/FoldioColors.kt`.

| Raw hex | Role | Foldio token (dark) | Match? |
|---|---|---|---|
| `#0a0a0c` | page background | `colorScheme.background` is `#0F0F11` | **NEW — darker than current `background`.** See FLAG-1. |
| `#1a1a1f` | card surface | `colorScheme.surface` (`#1A1A1F`) | ✅ exact |
| `#f2f2f7` / `#f2f2f4` | primary text | `colorScheme.onSurface` (`#F2F2F7`) | ✅ (`#f2f2f4` is a 3-LSB rounding of the same — treat as onSurface) |
| `#6b6b75` | section header + value + chevron | nearest `onSurfaceVariant` is `#8E8E9A` | **NEW — dimmer.** See FLAG-2. |
| `#a8a8b3` | leading row-icon tint | no token (between onSurface & onSurfaceVariant) | **NEW.** See FLAG-2. |
| `#4f8ef7` | toggle ON track, avatar bg | `colorScheme.primary` (`FoldioPrimary`) | ✅ exact |
| `#e9e9ee` | toggle knob | no token | **NEW** (knob highlight). See FLAG-2. |

Body text in `device-storage-card.md` and `change-password-redesign.md` use a couple more
(`#7c7c84`, `#8e8e9a`) — documented there.

---

## Layout — grouped rounded cards

The redesign moves Settings from a flat list to **grouped rounded cards, one per section.**

- **Page:** `background` (`#0a0a0c` raw — FLAG-1), single vertical scroll, items start.
- **Section header** (above each card): `pt 18, pb 8`, `px 32` (portrait) / `px 4` (landscape).
  Label = **Inter SemiBold 11sp, `#6b6b75`, UPPERCASE, letter-spacing 1sp** (≈ `labelSmall` recolored).
- **Card wrap:** `px 24` (portrait), `pb 4`.
- **Card:** `surface` (`#1a1a1f`), **corner radius 14dp**, `Column`, `clip` to rounded shape.
  Rows stack **FLUSH — there are NO divider nodes in the Figma source.** (The faint
  separation in older screenshots was row padding, not lines. Do not add dividers.)

### Row anatomy (`settings-row`)

- **Height 56dp** (default); **64dp** for the Account row and the two-line Background-sync row.
- `px 16`, `gap 12`, vertically centered (`Row`, `Alignment.CenterVertically`).
- **Leading icon:** 24×24dp box, Material Symbols Outlined, glyph 22dp, tint `#a8a8b3` (FLAG-2).
- **Label:** Inter Regular 14sp, `onSurface` (`#f2f2f7`), `weight(1f)`.
- **Optional value ("kv"):** Inter Regular 11sp, `#6b6b75`, end-aligned.
- **Trailing:** either a **toggle** OR a **chevron** (`chevron_right` 20dp, `#6b6b75`).
  Terminal-action rows (Clear cache) have NO chevron.

### Toggle (DS `toggle` 816:190, ON state)

- Track: `primary` (`#4f8ef7`), `h 28dp × w 48dp`, radius 14dp, padding 2dp, knob at end.
- Knob: `#e9e9ee` (FLAG-2), 24dp, radius 12dp.

### Account row (h64) — special

- Avatar 36×36dp, radius 18dp, bg `primary` (`#4f8ef7`), initial "P" Inter SemiBold 14sp white.
- Text column (gap 2dp): name "Phillipp Lackner" 14sp `onSurface`; email "p@gaines.dev" 11sp `#6b6b75`.
- **No chevron** on the account row.

---

## Section / row inventory (portrait order)

Material Symbols Outlined icon names are **authoritative** — use exactly these.

### ACCOUNT card
| Row | Icon | Trailing | Notes |
|---|---|---|---|
| Account (h64) | avatar (not an icon) | none | name + email |
| Change master password | `key` | chevron | → Change-password screen (`change-password-redesign.md`) |
| Sign out | `logout` | chevron | **Inside the Account card.** NOT a red/destructive row, NOT pinned to screen bottom. No "Delete account" row exists. |

### SECURITY card
| Row | Icon | Trailing | Notes |
|---|---|---|---|
| Unlock with biometrics | `verified_user` | toggle (ON) | |
| Auto-lock | `schedule` | kv "1 minute" + chevron | |

### SYNC card
| Row | Icon | Trailing | Notes |
|---|---|---|---|
| Sync on Wi-Fi only | `wifi` | toggle (ON) | |
| Background sync (h64, two-line) | `schedule` | toggle (ON) | label "Background sync" + subtitle "Foldio decides the cadence to save your battery." (11sp `#6b6b75`). **Portrait omits this row — see OPEN-ITEM-A.** |

### APPEARANCE card
| Row | Icon | Trailing | Notes |
|---|---|---|---|
| Theme | `brush` | kv "System" + chevron | |

### STORAGE card
| Row | Icon | Trailing | Notes |
|---|---|---|---|
| Device storage (sub-card) | `storage` | — | full breakdown — see `device-storage-card.md` |
| Manage offline files | `folder` | kv "2.1 GB" + chevron | → offline list (`offline-list-version.md`) |
| Clear cache | `delete` | kv "204 MB", **NO chevron** | terminal action — node `1658:10511` |

Bottom padding: 24dp.

**Full icon set:** `key`, `logout`, `verified_user`, `schedule`, `wifi`, `brush`, `storage`, `folder`, `delete`, `chevron_right`.

---

## Adaptive: portrait → landscape (2-column)

- **Portrait** (`1658:10423`): single column. Order **Account → Security → Sync → Appearance → Storage**. Section-header `px 32`.
- **Landscape / wide** (`1658:10551`): `Row`, `gap 24dp`, `pt 8 pb 24 px 24`. Two columns, each `weight(1f)` (≈ 360dp each). Section-header `px 4` (the column + outer `px 24` provide the inset).
  - **LEFT column** (`1658:10552`): Account, Security, Appearance.
  - **RIGHT column** (`1658:10553`): Sync, Storage.
- Row anatomy, colors, radii are **identical** across orientations.
- **Implementation:** reuse the existing `WindowSizeClass` / `isWide` adaptive branch already in `SettingsScreenContent`.

---

## Deviation flags (for dev + designer reconciliation)

- **FLAG-1 — page background `#0a0a0c` ≠ token `background` (`#0F0F11`).** The redesign page is ~1 step darker. Recommend NOT hardcoding: either accept `colorScheme.background` (`#0F0F11`, near-imperceptible delta) or introduce a token. Do not inline `#0a0a0c`.
- **FLAG-2 — three NEW greys with no token:** `#6b6b75` (header/value/chevron), `#a8a8b3` (row icon tint), `#e9e9ee` (toggle knob). Current dark `onSurfaceVariant` is `#8E8E9A`. These are settings-specific tints. **Designer decision needed:** adopt `onSurfaceVariant`/`outline` for these (slight visual drift) OR add extended tokens. Until resolved, devs should map header/value/chevron → `onSurfaceVariant` and accept the MINOR drift rather than hardcode.
- **OPEN-ITEM-A — portrait Sync card omits "Background sync"; landscape includes it.** Recommend including Background sync in **both** orientations (wired to `SyncPreferences.autoRefreshOffline`). Flagged to team-lead.
