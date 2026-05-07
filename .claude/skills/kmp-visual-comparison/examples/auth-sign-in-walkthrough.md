# Walkthrough — Sign In screen, end-to-end

This is the canonical worked example for the 5-phase comparison pipeline. Substitute your screen's `nodeId` and `fileKey` from `docs/design-cache/<feature>.md`.

The screen used here is **Auth Sign In Default** — `nodeId: "1:805"`, `fileKey: "p3GmbWG5ZFgHFM4BzXHzCw"`.

---

## Setup

```bash
mkdir -p /tmp/visual-comparison/auth-sign-in
cd /tmp/visual-comparison/auth-sign-in
SKILL=/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio/.claude/skills/kmp-visual-comparison
```

Make sure an emulator or device is connected and the debug APK is installed:

```bash
adb devices                                    # confirm one device
./gradlew :androidApp:installDebug             # ensure latest build is on device
adb shell am start -n com.plcoding.foldio/.MainActivity
# navigate to the Sign In screen manually, or via deep link if available
```

---

## Phase 1 — CAPTURE

**Figma side** (agent invokes MCP tools, saves outputs to disk):

```text
mcp__figma__get_metadata(nodeId: "1:805", fileKey: "p3GmbWG5ZFgHFM4BzXHzCw")
  → save raw XML to /tmp/visual-comparison/auth-sign-in/figma-raw.xml

mcp__figma__get_variable_defs(nodeId: "1:805", fileKey: "p3GmbWG5ZFgHFM4BzXHzCw")
  → save raw JSON to /tmp/visual-comparison/auth-sign-in/figma-vars.json

mcp__figma__get_screenshot(nodeId: "1:805", fileKey: "p3GmbWG5ZFgHFM4BzXHzCw")
  → returns inline PNG; save to /tmp/visual-comparison/auth-sign-in/figma.png
```

**App side** (android-cli + adb):

```bash
android layout --pretty --output=./app-raw.json
android screen capture -o ./app.png
android screen capture --annotate -o ./app-annotated.png
```

Artifacts:
```
/tmp/visual-comparison/auth-sign-in/
├── figma-raw.xml
├── figma-vars.json
├── figma.png
├── app-raw.json
├── app.png
└── app-annotated.png
```

---

## Phase 2 — NORMALIZE

```bash
python3 $SKILL/scripts/normalize_figma.py figma-raw.xml \
  --variables figma-vars.json \
  --output figma-tree.json

python3 $SKILL/scripts/normalize_android.py app-raw.json \
  --output app-tree.json
# (--density auto-detects via `adb shell wm density`; pass --density=420 to override)
```

Both files now share the same shape: `{ nodeId, name, type, bounds, tokens, text, children }`. Bounds are in **dp** on both sides.

Spot-check the tree if you want:
```bash
python3 -c "
import json
t = json.load(open('app-tree.json'))
def walk(n, depth=0):
    label = n.get('text') or n.get('resourceId') or n['name']
    b = n['bounds']
    print('  '*depth, f\"{label} [{b['x']:.0f},{b['y']:.0f} {b['width']:.0f}x{b['height']:.0f}]\")
    for c in n.get('children', []): walk(c, depth+1)
walk(t)
"
```

---

## Phase 3 — DIFF

```bash
python3 $SKILL/scripts/diff_trees.py figma-tree.json app-tree.json \
  --tolerance-dp=4 \
  --output=drift-report.json
```

Read `drift-report.json`. The shape is:
```json
{
  "summary": {"critical": 0, "major": 1, "minor": 2, "deviation": 0},
  "matchedPairs": 14,
  "unmatchedFigma": 1,
  "unmatchedApp": 0,
  "toleranceDp": 4.0,
  "findings": [...]
}
```

See `examples/drift-report.example.json` for a full sample with one of each severity.

**Exit codes** (with `--exit-on-major`): 0 if no CRITICAL/MAJOR; 1 otherwise. Useful for a future CI gate; off by default so the agent can read the report regardless.

---

## Phase 4 — VISUAL pass

The structural diff cannot see:
- Gradients, shadows, blur
- Canvas-drawn icons (`Canvas { drawPath(...) }`)
- Lottie / animated content
- Color drift on screens that don't expose tokens through `android layout`

Open `figma.png` and `app.png` side by side via the `Read` tool. For each visual-only finding, **append** an entry to `drift-report.json` with the same shape:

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

If `android layout` failed (animation, WebView), use `app-annotated.png` and `android screen resolve --string "#3"` to locate elements. Mark every such finding with `"source": "annotated-screenshot"` so reviewers know it bypassed the structural check.

---

## Phase 5 — NARRATE

Read `drift-report.json` and write a human-facing audit at:

```
docs/reviews/auth-sign-in-visual-audit.md
```

Suggested structure:

```markdown
# Sign In — Visual Audit (2026-05-07)

**Source artifacts:** /tmp/visual-comparison/auth-sign-in/
**Drift summary:** 0 CRITICAL · 1 MAJOR · 2 MINOR · 0 DEVIATION

## CRITICAL
_None._

## MAJOR
- **Text mismatch on Primary CTA** — Figma `1:809` says "Sign In", app shows "Log In".
  - Fix: update `R.string.sign_in_button_label` to "Sign In".

## MINOR
- Email field 6dp lower than Figma (within 8dp band) — `1:807`.
- Password field 6dp lower than Figma — `1:808`.
  - Both rooted in shared field padding constant; one fix covers both.

## Visual-only
- _None this pass._

## Verdict
Block merge until MAJOR is resolved. MINORs documented; not blocking.
```

The drift JSON is the artifact of record; the markdown is the narrative. Both should ship in the PR.

---

## Re-running after a fix

After the dev pushes a fix, re-run only Phase 1 (app side) → Phase 2 (app side) → Phase 3:

```bash
android layout --pretty --output=./app-raw.json
android screen capture -o ./app.png
python3 $SKILL/scripts/normalize_android.py app-raw.json --output app-tree.json
python3 $SKILL/scripts/diff_trees.py figma-tree.json app-tree.json --output drift-report.json
```

Compare the new summary to the previous one. If counts dropped to zero CRITICAL/MAJOR, you're done. Update the audit markdown to mark the resolved findings.
