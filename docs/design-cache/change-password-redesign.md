# Change Master Password — Design Cache (Redesign)

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Form (typing + mismatch error): `1614:9737`
> Top save-error banner variant: `1667:10504`
> Success snackbar: `1642:10311`
> Spec: `docs/spec-sections/015-security-spec.md` + `001-auth-sessions-spec.md`
> Date: 2026-06-16
> Cache Status: FRESH — authored from team-lead Figma captures
> Source artifacts: `docs/design-cache/figma-raw/change-password-1614-9737.txt`,
> `change-password-banner-success-1667-1642.txt`
>
> **Dark mode only.** `get_variable_defs` empty → raw hex mapped to nearest token.
> **DS source of truth:** reuses `input-field` (819:220), `password-rule-row` (813:200/813:221),
> `inline-card` Kind=error (813:293), `button` Primary (817:198), `snackbar` Success (820:192).

---

## Screenshots (proof)

| State | Screenshot |
|---|---|
| Normal / typing (focused field + partial rules) | `screenshots/changepw-normal-1614-9737.png` |
| Error (mismatch inline + top save-error banner) | `screenshots/changepw-error-1667-10504.png` |
| Success (bottom snackbar) | `screenshots/changepw-success-1642-10311.png` |

> Verify: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1614-9737

---

## Screen chrome

- Screen 390dp wide, bg `#0a0a0c` (see settings FLAG-1; prefer `colorScheme.background`).
- **Bottom nav bar present** (Home/Files/Recents/Sync/Settings) — this screen lives in the Home chrome, reached from Settings → Change master password.
- **App bar** (BackTitle, h56, `pl 8 pr 16`, gap 4): back `arrow_back` (Material Symbols Outlined) 22dp `onSurface` in a 40×40dp icon button; title "Change master password" Inter SemiBold 18sp `onSurface`.
- **Body:** `Column`, `gap 12dp`, `pt 16 pb 24 px 16`.

---

## Body anatomy (top → bottom)

1. **Intro paragraph** — Inter Regular 13sp, `#a8a8b3` (settings FLAG-2 grey → `onSurfaceVariant`), full width. Transcribe EXACTLY:
   > "Your master password protects your account and encrypts every file. Foldio cannot recover it if you forget — choose something memorable but hard to guess."

2. **Field: CURRENT PASSWORD** (DS `input-field` 819:220, Password kind)
   - Label: Inter Medium 12sp, `#8e8e9a` (`onSurfaceVariant`), UPPERCASE, tracking 0.48sp.
   - Box: bg `surface` (`#1a1a1f`), border `outline` (`#2a2a32`) 1dp, radius 12dp, h ~51dp, `px 17`.
   - Value text: 15sp `onSurface`, letter-spacing 3sp (masked dots).
   - Trailing: `visibility_off` 18dp `#8e8e9a`.

3. **Field: NEW PASSWORD** — FOCUSED variant: border `primary` (`#4f8ef7`) **1.5dp** (blue focus ring). Otherwise identical anatomy.

4. **Password rules checklist** (DS `password-rule-row` — partial 813:200 / met 813:221)
   - **Header:** Inter SemiBold 12sp, `#8e8e9a`, tracking 0.48sp.
     - while typing / not all pass → **"Partially met (typing)"**
     - all rules pass → **"All met ✓"**
   - **Rule rows** (gap 7dp): leading glyph 14dp + label Inter Regular 13sp, indent 21dp.
     - PASS → glyph `check`, color `success` (`#23c55e`).
     - FAIL → glyph `close`, color `error` (`#f24d4d`).
   - **RULES — exactly 4, in this order:**
     1. At least 9 characters
     2. At least one digit
     3. At least one uppercase letter
     4. At least one special character
   - **FLAG-4 (reconcile):** see below.

5. **Field: CONFIRM NEW PASSWORD**
   - **ERROR variant (mismatch):** box border `error` (`#f24d4d`) **1.5dp**; below the box an inline error row: glyph `error_outline` 13dp `#f24d4d` + text "Passwords don't match." Inter Regular 12sp `#f24d4d`.

6. **Primary CTA "Change Password"** (DS `button` Primary): bg `primary` (`#4f8ef7`), radius 12dp, `py 15 px 24`, full width, Inter SemiBold 15sp white.
   - **DISABLED variant** (confirm mismatches / form invalid): same shell at **opacity 38%**.

---

## State matrix

| State | Node | Rules header | Confirm field | CTA | Extra |
|---|---|---|---|---|---|
| Typing (partial) | `1614:9737` D | "Partially met (typing)" | normal | enabled | — |
| Mismatch error | `1614:9737` E | "All met ✓" (all green) | **error border + "Passwords don't match."** | **disabled (38%)** | — |
| Server save error | `1667:10504` | "Partially met (typing)" | normal | enabled | **TOP banner** (see below) |
| Success | `1642:10311` | form stays visible | normal | — | **bottom snackbar** (see below) |

### Top save-error banner (`1667:10504`)

Inserted as the **FIRST body child** (above the intro paragraph). DS `inline-card` Kind=error (813:293):
- bg `rgba(242,77,77,0.08)`, border `rgba(242,77,77,0.25)` 1dp, radius 14dp, h 64dp, `px 17 py 15`, gap 10dp.
- glyph `error` (Material Symbols) 16dp `error` (`#f24d4d`) + text Inter Regular 13sp `#f24d4d`, line-height 19.5:
  > "Couldn't save changes. Check your connection and try again."
- Maps to existing `FoldioInlineErrorBanner`. Use for **save/network (non-field) errors only.** Wrong-current-password stays a field-level error on the CURRENT PASSWORD field; mismatch stays the inline confirm error.

### Success snackbar (`1642:10311`)

- Form stays visible; on the 202 the request only **stages** the change (two-phase backend — see CONFLICT-1), so the snackbar is **Info kind** with text "Check your email to confirm the change" — NOT "Master password changed" (the password is not changed until the emailed link is confirmed). The passphrase-saved dialog is kept (master key is unrecoverable).

---

## Color token map

| Raw hex | Role | Token |
|---|---|---|
| `#4f8ef7` | focus ring, CTA bg | `colorScheme.primary` ✅ |
| `#23c55e` | rule pass glyph, success snackbar | `extended.success` / `FoldioSuccess` ✅ |
| `#f24d4d` | rule fail, mismatch border, inline error, banner | `colorScheme.error` / `FoldioError` ✅ |
| `rgba(242,77,77,0.08/0.25)` | banner bg / border | `error` @ alpha ✅ |
| `#1a1a1f` | field bg | `colorScheme.surface` ✅ |
| `#2a2a32` | field border | `colorScheme.outline` ✅ |
| `#8e8e9a` | labels, visibility icon | `colorScheme.onSurfaceVariant` ✅ |
| `#a8a8b3` | intro paragraph | settings FLAG-2 grey → `onSurfaceVariant` (MINOR drift) |
| `#f2f2f7` | values, title | `colorScheme.onSurface` ✅ |

**No new color tokens needed** for this screen — all map to existing tokens (the only grey drift is the intro paragraph, shared with settings FLAG-2).

---

## Implementation notes (Unit 6)

- Reuse existing `PasswordChangeScreen` + `FoldioPasswordRulesChecklist` + `FoldioInlineErrorBanner`.
- **Remove** the standalone `Stage.Pending` screen; keep the passphrase-saved dialog (master key unrecoverable).
- On 202 (staged), emit a one-time event → `FoldioSnackbar` (Info) "Check your email to confirm the change" then pop to Settings. Do NOT show "Master password changed" — the change is two-phase (CONFLICT-1); the emailed `/auth/password-change/confirm` link completes it.
- Keep the existing `changePassword` call + field-level current-password error mapping.

## Deviation flags

- **FLAG-4 — Figma shows exactly 4 rules; reconcile against the app's canonical validator.** The rules are: ≥9 chars, ≥1 digit, ≥1 uppercase, ≥1 special. **The dev must match `AuthValidator`'s canonical rule set** — if the validator evaluates a different set/count (e.g. also requires a lowercase letter → 5 rules), the screen must render the validator's rules, not Figma's 4. Registration shares this validator, so any divergence must be surfaced to the user, not hidden. **Do not hardcode the 4 Figma rules if the validator disagrees.**
