---
name: kmp-visual-comparison
description: Visual verification toolkit — diff Figma designs against the live Android app as both a normalized text tree (structural) and side-by-side screenshots (visual). Load this skill whenever you need to confirm UI correctness: design audit, acceptance check, bug investigation, or any moment you suspect drift. Produces a machine-readable drift-report.json plus a human-facing audit markdown.
tools:
  - Bash
  - Read
  - Write
  - Edit
mcpServers:
  - figma
skills:
  - android-cli
  - "figma:figma-use"
---

# Visual Comparison Toolkit

Use this skill any time you need to answer "does the app look like the design?". It runs a five-phase pipeline that combines **structural text diff** (Figma tree vs Android view tree) with a **visual pass** (Figma PNG vs app screenshot vs Compose golden), and emits a single `drift-report.json` the agent narrates into an audit doc.

```
1. CAPTURE   agent → MCP + adb           → raw artifacts on disk
2. NORMALIZE scripts                      → figma-tree.json + app-tree.json (both in dp)
3. DIFF      script                       → drift-report.json (machine-readable findings)
4. VISUAL    agent multimodal             → appends visual-only findings to drift-report.json
5. NARRATE   agent → docs/reviews/...md   → human-facing audit markdown
```

The structural diff catches what eyeballs miss (small bounds drift, wrong text, missing components, double scaffolds). The visual pass catches what the tree can't see (gradients, canvas-drawn icons, motion). You need both.

---

## Quick Start

```bash
SKILL=/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio/.claude/skills/kmp-visual-comparison
WORK=/tmp/visual-comparison/<feature> ; mkdir -p $WORK ; cd $WORK

# Phase 1 — app side (Figma side: agent calls MCP and saves outputs)
android layout --pretty --output=./app-raw.json
android screen capture -o ./app.png

# Phase 2 — normalize
python3 $SKILL/scripts/normalize_figma.py figma-raw.xml --variables figma-vars.json -o figma-tree.json
python3 $SKILL/scripts/normalize_android.py app-raw.json -o app-tree.json   # auto-detects density

# Phase 3 — diff
python3 $SKILL/scripts/diff_trees.py figma-tree.json app-tree.json -o drift-report.json

# Phase 4 — visual pass: Read figma.png + app.png, append visual-only findings to drift-report.json
# Phase 5 — write docs/reviews/<feature>-visual-audit.md from drift-report.json
```

Full worked example: [`examples/auth-sign-in-walkthrough.md`](examples/auth-sign-in-walkthrough.md). Sample output: [`examples/drift-report.example.json`](examples/drift-report.example.json).

---

## Phase 1 — CAPTURE

Three Figma sources, three Android sources. Save everything to a single working dir (`/tmp/visual-comparison/<feature>/`) so the rest of the pipeline can find them.

| Source | Tool | Output file | Use |
|---|---|---|---|
| Figma node tree | `mcp__figma__get_metadata` | `figma-raw.xml` | Structural input to normalizer |
| Figma tokens | `mcp__figma__get_variable_defs` | `figma-vars.json` | Resolves color/spacing/type variables |
| Figma screenshot | `mcp__figma__get_screenshot` | `figma.png` | Visual reference for Phase 4 |
| Android view tree | `android layout --pretty --output=...` | `app-raw.json` | Structural input to normalizer |
| Android screen | `android screen capture -o ...` | `app.png` | Visual reference for Phase 4 |
| Android annotated | `android screen capture --annotate -o ...` | `app-annotated.png` | Element location when JSON misses things |

**Prerequisite:** load `figma:figma-use` skill before any Figma MCP call — it is mandatory.

**Figma URL parsing:** `figma.com/design/<fileKey>/<name>?node-id=<nodeId>` — convert hyphen `-` to colon `:` in nodeId (`309-91` → `309:91`). Node IDs and file keys for this project's screens live in `docs/design-cache/<feature>.md`.

If `mcp__figma__get_screenshot` is blocked, use `mcp__figma__get_design_context` as fallback and tag any Phase 4 finding as **image comparison skipped**.

If `android layout` fails (animation playing, WebView on screen), capture an annotated screenshot and resolve elements via:
```bash
android screen resolve --screen ./app-annotated.png --string "#3"
```

---

## Phase 2 — NORMALIZE

Both normalizers emit the same shape so the diff can compare them directly:

```json
{
  "nodeId": "1:805",
  "name": "Sign In Default",
  "type": "FRAME",
  "bounds": {"x": 0, "y": 0, "width": 360, "height": 800},
  "tokens": {"backgroundColor": "#4F8EF7"},
  "text": "Sign In",
  "children": [...]
}
```

### `scripts/normalize_figma.py`

```bash
python3 $SKILL/scripts/normalize_figma.py figma-raw.xml \
  --variables figma-vars.json \
  --output figma-tree.json
```

Walks the metadata XML depth-first, resolves variable references against `get_variable_defs` so leaf nodes carry concrete hex/dp values. Tolerates Figma's attribute-name variation (lowercase/uppercase, `id` vs `nodeId`, etc.).

### `scripts/normalize_android.py`

```bash
python3 $SKILL/scripts/normalize_android.py app-raw.json \
  --output app-tree.json
# --density=<dpi> if adb auto-detect fails
```

- Converts px → dp using `adb shell wm density` auto-detect (override with `--density=420`).
- Reconstructs nesting via bounds containment: a node is a child of its smallest enclosing ancestor. Synthetic root wraps siblings that don't share a real parent.
- Drops noise: status bar, navigation bar, decor view, system UI overlays.

---

## Phase 3 — DIFF

```bash
python3 $SKILL/scripts/diff_trees.py figma-tree.json app-tree.json \
  --tolerance-dp=4 \
  --output drift-report.json
```

**Matching:** greedy best-pair by `0.6 × IoU + 0.25 × text_similarity + 0.15 × name_similarity`. Above the match threshold (default 0.25), the highest-scoring pair wins. Unmatched Figma nodes that look required (text-bearing, frame/instance, named like a component) become CRITICAL `presence` findings. Unmatched app nodes are reported in the summary (`unmatchedApp`) but not flagged — extra elements are usually noise (decorations, internal compose nodes).

**Per-pair checks:**
- **Bounds drift** — `Δx, Δy, Δw, Δh` in dp. Within tolerance → ignored. Within 2× tolerance → MINOR. Above → MAJOR.
- **Text equality** — Figma `characters` vs app `text`. Mismatch → MAJOR.
- **Color tokens** — only meaningful if the app side carries tokens (today android-cli does not expose them; reserved for future enrichment).

**Built-in structural check:** counts `bottom_navigation` resourceIds. More than one → CRITICAL `structure` finding (double scaffold).

**Severity table:**

| Severity | Definition | Blocks merge? |
|---|---|---|
| **CRITICAL** | Structural bug visible to user — double bars, content under status bar, missing required component | Yes |
| **MAJOR** | Spec-violating visual — wrong text, wrong color token, bounds drift > 2× tolerance, missing designed state | Yes |
| **MINOR** | Cosmetic drift — bounds drift within (tolerance, 2× tolerance], font weight one step off | No — document |
| **DEVIATION** | Intentional or data-limited difference | No — document in `docs/deviations/` |

**Exit codes:** with `--exit-on-major`, the script returns 1 if any CRITICAL/MAJOR findings exist (useful for CI gating later). Off by default so the agent always gets to read the report.

---

## Phase 4 — VISUAL pass

The structural diff is blind to:
- Gradients, shadows, blur, opacity
- Canvas-drawn icons (`Canvas { drawPath(...) }`)
- Lottie / animated content
- Color drift on screens that don't expose tokens through `android layout`
- Pixel-level rendering differences

Use multimodal vision: open `figma.png` and `app.png` side by side via the `Read` tool. For any visual-only finding, **append** an entry to `drift-report.json` (the diff script left it as one consolidated artifact):

```json
{
  "severity": "MINOR",
  "dimension": "visual",
  "message": "Sign In button has flat fill in app vs gradient in Figma",
  "figmaNodeId": "1:809",
  "figmaName": "Primary CTA",
  "appResourceId": "com.plcoding.foldio:id/sign_in_button"
}
```

Use `Edit` to insert into the existing JSON; bump the `summary` counts to match.

If a Compose golden PNG exists for this screen (`androidApp/src/screenshotTestDebug/reference/...`), Read it too and add a `dimension: "golden"` finding if the live app and the golden disagree — that's a regression worth flagging separately from Figma drift.

---

## Phase 5 — NARRATE

Read `drift-report.json` and write the human-facing audit:

```
docs/reviews/<feature>-visual-audit.md
```

Group findings by severity, cite each by `figmaNodeId` so reviewers can navigate to the design, and recommend a fix per MAJOR/CRITICAL item. The drift JSON is the artifact of record; the markdown is the narrative. Ship both in the PR.

Sample structure in [`examples/auth-sign-in-walkthrough.md`](examples/auth-sign-in-walkthrough.md) → "Phase 5 — NARRATE".

---

## Re-running after a fix

Phases 1 + 2 + 3 (app side only) — Figma side does not change unless the design did:

```bash
android layout --pretty --output=./app-raw.json
android screen capture -o ./app.png
python3 $SKILL/scripts/normalize_android.py app-raw.json --output app-tree.json
python3 $SKILL/scripts/diff_trees.py figma-tree.json app-tree.json --output drift-report.json
```

If CRITICAL/MAJOR counts hit zero, mark the resolved findings in the audit markdown and you're done.

---

## Limitations

- **Compose nodes often have no `resourceId`.** Many composables don't set `Modifier.testTag`, so the app tree leans on bounds + text for matching. Add `Modifier.testTag` to anything important if drift detection misses it.
- **Canvas-drawn content is invisible to `android layout`.** Falls back to the Phase 4 visual pass.
- **Density rounding.** dp conversion uses `round(px × 160 / density, 1)`. Half-dp differences are noise; the default 4dp tolerance absorbs them.
- **Bounds-containment nesting is heuristic.** Overlapping siblings can produce a wrong parent. Documented; rarely affects findings because the diff matches by IoU + text, not by tree position.
- **No iOS support.** android-cli is Android-only. iOS tree capture (xcrun simctl + accessibility audit) is a follow-up.
- **Color comparison is conditional.** Figma carries tokens; android-cli does not. Color findings only fire if a future capture mode adds tokens to the app side, OR via Phase 4 visual inspection.

---

## No device available

Without a connected device, skip Phase 1 app-side capture, Phase 2 app-side normalize, and Phase 3. Use Figma MCP screenshots + Compose goldens (Phase 4 only). Note in the final audit: **Structural diff: skipped — no device connected**. Recommend connecting a device before merge for CRITICAL checks.

---

## Tests

```bash
python3 $SKILL/scripts/tests/test_diff_trees.py
```

7 self-contained tests covering identical trees, color drift, missing component, bounds drift (MAJOR + MINOR bands), text mismatch, double scaffold. No external dependencies.

---

## Related skills

- `android-cli` — full command reference for `android layout`, `android screen capture`, `android screen resolve`, `android run`, `android emulator`
- `figma:figma-use` — mandatory prerequisite before any Figma MCP call
- `kmp-compose-screenshot` — golden recording patterns and `@PreviewTest` conventions; this skill consumes goldens, kmp-compose-screenshot produces them
