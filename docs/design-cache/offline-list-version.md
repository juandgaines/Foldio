# Offline List (with version) — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Node: `1650:10329` (Offline list — "Manage offline files")
> DS row component: `file-list-item · v2` (`1375:8169`), `sync-badge` (`1001:472`)
> Spec: `docs/spec-sections/008-offline-access-spec.md` + `005-file-versioning-spec.md`
> Date: 2026-06-16
> Cache Status: FRESH — authored from team-lead Figma capture
> Source artifact: `docs/design-cache/figma-raw/offline-list-1650-10329.txt`
>
> **Dark mode only.** Reuses the EXISTING DS file row — this is a single-line delta, not a new component.

---

## Screenshot (proof)

| Screen | Screenshot |
|---|---|
| Offline list (rows = file-list-item v2, Sync=Available) | `screenshots/offline-list-1650-10329.png` |

> Verify: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1650-10329

---

## The ONLY delta

Rows are the **existing** `file-list-item · v2` (DS `1375:8169`) at **Sync = Available**.
The single change vs. the current app is the **meta subtitle now embeds the version number**:

```
{size} · v{N} · Available offline
```

Examples (transcribed from Figma):
- `2.4 MB · v3 · Available offline`
- `412 KB · v5 · Available offline`
- `18.7 MB · v2 · Available offline`
- `180 KB · v8 · Available offline`
- `76 KB · v4 · Available offline`
- `3.1 MB · v6 · Available offline`

`v{N}` is inserted **between** the size and `Available offline`, separated by ` · ` (space · space).

**Implementation:** thread `versionNumber` into the existing `FileItemRow.kt` meta line. The
"Older version" stale chip (#163) behavior **stays unchanged** — do not remove it.

---

## Row spec (for reference — already-shipped DS component)

`file-list-item · v2`, `Sync=Available`:

- bg `surface` (`#1a1a1f`), height **72dp**, radius 12dp, `px 16 / py 12`, `gap 12dp`,
  horizontal margin 16dp (w 358dp in a 390dp frame), rows 80dp apart (72 + 8 gap).
- **File icon:** 48×48dp, radius 10dp, bg = file-kind tint @ 0.18 alpha, glyph 22dp:
  | Kind | Bg tint | Glyph | Token |
  |---|---|---|---|
  | PDF | `rgba(242,77,77,0.18)` | `picture_as_pdf` | `colorScheme.error` @ 0.18 |
  | Doc/Xls | `rgba(79,142,247,0.18)` | `description` | `extended.fileKindDocuments` @ 0.18 |
  | Zip | `rgba(245,166,35,0.18)` | `folder_zip` | `extended.warning` @ 0.18 (≈ `fileKindArchives`) |
  | Image | `rgba(79,142,247,0.18)` | `image` | `extended.fileKindDocuments` @ 0.18 |
- **Text column** (gap 2dp, weight 1f, ellipsis):
  - name: **JetBrains Mono Medium 14sp**, `onSurface` (`#f2f2f7`).
  - meta: **JetBrains Mono Regular 12sp**, `#8e8e9a` (`onSurfaceVariant`) → `{size} · v{N} · Available offline`.
- **Sync badge (Available):** bg `success` green (`#23c55e`), radius 10dp, 20dp, glyph `cloud_done` 12dp white.
- **Kebab:** 32×32dp, `more_vert` 20dp `#8e8e9a`.

---

## Notes / flags

- **JetBrains Mono** is used for the row name + meta. Per existing `[[project_jetbrains_mono_not_bundled]]` (designer memory), **JetBrains Mono is NOT wired into the Foldio theme** — the current row likely renders Inter. This is a pre-existing DS gap, not introduced by this change; the version delta does not depend on it. Devs should keep the existing FileItemRow typography (do not block on the mono font) and the DS-font follow-up tracks separately.
- `sync-badge` semantics (DS `1001:472`): Available = `cloud_done`; Unavailable = `cloud_off`; Stale = inline "?" rendered by the row (NOT the badge).
- No new color tokens. No new DS component. **Single-field change** — lowest-risk unit in this batch.
