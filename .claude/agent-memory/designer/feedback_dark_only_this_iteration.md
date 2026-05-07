---
name: Dark mode only — light deferred
description: Light-mode is descoped for the current 2026-05-07 design-cache regeneration iteration; do not block on light variants
type: feedback
---

For the 2026-05-07 design-cache regeneration iteration, all feature design
caches (auth, home, files, search, recents, sync, edge cases, settings,
opening files) ship dark mode only. Existing `ColorScheme.extended.*` tokens
are canonical and reused as-is.

**Why:** the user explicitly descoped light mode for this iteration to keep
the regeneration tractable after the Figma file was revised. Previous caches
(e.g. `light-theme.md`, `auth-light-theme-code-audit.md`,
`light-theme-code-audit.md`) targeted a separate light-theme migration that
is paused.

**How to apply:** when writing or auditing a feature design cache, do **not**
add `Theme=Light` variants, do **not** flag missing light frames as drift, do
**not** propose re-keying tokens for a light palette. The DS inventory
(`docs/design-cache/ds-components-inventory.md`) explicitly notes that every
component but `toggle` ships dark only — that is the intended state for now.
