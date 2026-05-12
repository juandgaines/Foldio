---
name: figma-component-states
description: Author Figma design-system components so every visual state (Default, Focused, Error, Disabled, Loading, etc.) can be switched from a single variant property in the right rail — no layer hiding, no detaching, no fork-and-modify. Use this skill whenever building a new DS component, adding a state or variant to an existing component, cleaning up a component-set master for generic reuse, deciding whether to use an instance vs a bespoke frame, or noticing duplicated/forked atoms across screens. Also covers the Figma Plugin API authoring pitfalls (auto-layout sizing-mode order, ABSOLUTE positioning order, glyph cloning) that block state switchability in practice. Trigger on phrases like "new variant", "add a state", "make this reusable", "component master", "Kind=", "State=", "instance vs custom", or any task involving a Figma componentSet, master, or instance.
---

# Develop Figma components with switchable states

## Core principle

A component is *state-switchable* when a consumer can change its visual state by flipping a single variant property in the right rail — no layer hiding, no detaching, no copy edits, no fork-and-modify. The investment is at master-time; the payoff is every downstream instance, on every screen, forever.

If a designer has to detach an instance to get the state they need, the component failed. If they have to duplicate the frame and hand-tweak it, the component failed. If they need a Slack message to ask "is there a Disabled variant?", the component failed.

## When to use this skill

- Authoring a new component in the DS for the first time
- Extending an existing component with a new state (Loading, Error, Disabled, etc.) or new size/layout
- Cleaning up a component-set master that's been themed for one use case and now needs to serve others
- Reviewing whether to drop a §05-style instance vs build a bespoke frame inside a larger composition
- Noticing the same atom duplicated and hand-modified across screens (a smell that points back to a missing variant)
- Authoring components via the `use_figma` plugin API specifically — the API has authoring-order traps that silently break state switchability

## Variant property naming

Match property names across components so consumers learn the system once. The Foldio DS uses these conventions:

- **Kind=** — semantic role of the component (`Kind=Password`, `Kind=Email`, `Kind=Status`, `Kind=ResolveEditEdit`, `Kind=ResolveDeletedElsewhere`)
- **State=** — interaction or runtime state (`State=Default`, `State=Hover`, `State=Focused`, `State=Pressed`, `State=Error`, `State=Disabled`, `State=Loading`)
- **Layout=** — structural arrangement (`Layout=Horizontal`, `Layout=Vertical`, `Layout=Stacked`)
- **Style=** — visual treatment (`Style=BottomBar`, `Style=Filled`, `Style=Outlined`)
- **Size=** — scale tier (`Size=XS`, `Size=S`, `Size=M`, `Size=L`)

Why this matters: mixing `Kind/Type/Variant/Role` for the same concept across components fragments the API. A designer who learned `State=Focused` on the text field should not also have to learn `Status=Active` on the button.

When a new component genuinely needs a property that doesn't fit, pick a new name carefully — and apply it everywhere that concept appears, not just locally.

## Build complete state sets up front, not one at a time

When a component is first authored, also author every realistic state. For a text field: Default, Focused, Error, Disabled. For a button: Default, Hover, Pressed, Disabled, Loading. For a dialog: Default + every `Kind=` your product surfaces (Resolve-Edit-Edit, Resolve-Deleted-Elsewhere, Confirm, Warning, etc.).

Three reasons to do this up front:

1. **Forces edge-case discovery before screens lock in.** Long error messages, missing optional labels, multi-line helper text — these surface during master design, not during late-stage screen review.
2. **Consumers can flip between states without filing a ticket.** The DS isn't a bottleneck.
3. **Catches layout fragility.** An Error state with helper text below the field will push the form down — does every consuming screen still fit? Better to discover this when the master is the only place to change.

Memory shortcut: this is the same lesson as "author complete flows for multi-step operations, not single screens." Component states are the atom-level version of that rule.

## Master cleanup — masters must stay generic

Variants frequently get themed for the *first* use case they were built for, and that theming leaks into every downstream instance. Common symptoms inside an instance:

- A variant-identifier text label showing through (e.g. a visible "Warning — Passphrase Confirm" tag baked into the master)
- A themed icon that doesn't match the variant's semantic name (a `key` glyph on a master named "Warning")
- Hardcoded copy that should be in a slot ("Have you saved your passphrase?" appearing in a generic Warning dialog)

Fix these at the master level so every instance inherits the cleanup. Pattern:

1. Hide the variant-identifier text label — `node.visible = false`
2. Swap themed icons to generic glyphs — clone a generic glyph node (`526:15` warning, etc.), copy fills, remove the old glyph, append the new one
3. Move baked-in copy into text slots that instances can override (title, body, helper, action labels)
4. Recenter containers if icon size changed (e.g. `820:215` from 26×26 → 36×36, then `820:214.x = (340 - 52) / 2 = 144`)

Litmus test: clone the master into a completely unrelated context (e.g. reuse a Passphrase-Confirm dialog as a Camera-Permission-Denied dialog or a Sign-Out dialog). Does it look right with zero overrides beyond the slots? If no, theme leakage remains.

## Prefer instances of DS atoms over bespoke forks

When you need a button (or any DS atom) inside a larger composition, drop an instance of the §05 button componentSet — not a custom frame with the same fills, radius, and label. Why:

- State changes (hover, focused, disabled, loading) propagate from the §05 master to every consumer automatically
- Token/color shifts hit one place
- The right-rail variant dropdown becomes the maintenance UI for the entire system
- A dialog built from §05 button instances rather than bespoke frames is fully state-switchable for free

If §05 doesn't have the size or variant you need, **add the variant to §05** — don't fork. The temptation is "just this once, I'll build a bespoke button." In practice "just this once" multiplies; by the time the DS reviewer catches it, the bespoke pattern is in 12 places and untangling is a multi-day retrofit (cf. the dialog 820:244 retrofit — 12 of 17 bespoke buttons converted to §05 instances).

When in doubt: instance first, fork only after you've tried and failed to express the need as a §05 variant.

## Figma Plugin API authoring pitfalls

These traps are specific to authoring via the `use_figma` plugin (or the underlying Figma Plugin API). Each one silently breaks state switchability — the variant *exists* but the geometry collapses, the icon ends up at the wrong coordinates, or the slot won't accept overrides.

### Pitfall 1 — Auto-layout sizing-mode order

Setting `layoutMode` on a frame resets its sizing mode to AUTO (hug content). If you `resize()` first and then set `layoutMode`, the frame collapses to its child content. An 88×88 icon-wrap with a 44pt glyph child becomes 44×88. A 72×72 circular shutter becomes a 54×72 oval. State-switching on a collapsed component looks fine in the master but reflows every consumer.

Correct order:

```
frame.layoutMode = 'HORIZONTAL'   // or VERTICAL
frame.primaryAxisSizingMode = 'FIXED'
frame.counterAxisSizingMode = 'FIXED'
frame.resize(W, H)
```

Retroactive sweep heuristic: find frames where `width < height × 0.7` AND `layoutMode === 'HORIZONTAL'` AND `primaryAxisAlignItems === 'CENTER'` AND a single TEXT child. They've almost certainly collapsed.

### Pitfall 2 — ABSOLUTE positioning order

Setting `child.x` and `child.y` *before* appending to an auto-layout parent, or *before* switching `layoutPositioning` to `'ABSOLUTE'`, leaves the child at (0, 0). Auto-layout positioned the child at flow-position first, and your x/y assignment lost the race.

Correct order:

```
parent.appendChild(child)
if ('layoutPositioning' in child) child.layoutPositioning = 'ABSOLUTE'
child.x = 55
child.y = 110
```

### Pitfall 3 — Material Symbols glyphs can't be loaded fresh

`figma.loadFontAsync({family: 'Material Symbols Outlined', style: 'Regular'})` errors. Build a glyph registry by `findAll`-ing existing TEXT nodes per glyph and `clone()`-ing them. The `.characters` field on a clone CANNOT be used to switch glyphs (no ligature recompute on clone) — so the registry must be keyed by glyph, not by source node.

Glyph cloning with correct sizing: `clone()` → set `fontSize=N` → set `textAutoResize='WIDTH_AND_HEIGHT'`. NOT `textAutoResize='NONE'` followed by `resize()` — that produces wrong glyph centering inside the auto-layout wrapper.

### Pitfall 4 — Instances are structurally read-only

Cannot `appendChild` or `insertChild` to change the structure of an instance (e.g. a `1177:5238` picker-dialog instance). If a state needs an extra overlay layer or a structural addition the master doesn't have, build a custom version from scratch using the master only as visual reference, then promote that custom version back into the componentSet as a new variant once the shape stabilizes.

### Other fonts

- JetBrains Mono Semi Bold doesn't exist in the Foldio file — only Regular and Medium. Use Inter Semi Bold for any uppercase/bold mono-look label.

## Component review checklist

Before committing a new component or variant, walk this list:

- Variant property names match the DS conventions (`Kind=`, `State=`, `Layout=`, `Style=`, `Size=`)
- Every realistic runtime state has a variant (not just the happy path)
- No variant-identifier text labels are visible inside instances
- No themed icons baked into "generic" variants
- All copy that varies between uses lives in text slots, not in master-level text nodes
- Atoms inside the component (buttons, inputs, chips) are §05-style instances, not bespoke frames
- Auto-layout frames have `primaryAxisSizingMode` and `counterAxisSizingMode` explicitly set (not relying on the default after a `layoutMode` change)
- A different-domain consumer (e.g. a Sign-Out dialog re-using a Passphrase-Confirm master) renders correctly with only slot overrides

## Working efficiency

- **Section sweeping beats per-screen debug.** When a layout bug hits one phone, it almost always hit many — `figma.root.findAll(predicate)` finds all instances; one resize loop fixes them.
- **Fix at the master, not the instance.** A bug in an instance that's also present in the master will reappear the next time someone drops a fresh instance. Push the fix up.
- **Document the variant in the description.** When you add a variant, write a one-line description on the master so the next consumer doesn't have to guess what `Kind=ResolveEditEdit` means.
