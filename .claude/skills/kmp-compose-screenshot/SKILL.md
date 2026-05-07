---
name: kmp-compose-screenshot
description: Capture and verify Compose UI screenshots against golden references using the Compose Preview Screenshot Testing plugin. Use when building new screens, migrating the design system (DSM tracks), reviewing UI changes, or verifying visual regressions in Phase 6/7 of the improvement or feature pipelines.
---

# Compose Preview Screenshot Testing

Headless screenshot capture and visual regression testing for Compose screens. Uses Google's official `com.android.compose.screenshot` plugin (v0.0.1-alpha14) to render `@PreviewTest @Preview` composables into PNGs without a device or emulator.

Closes the DSM-001 gap: agents can now compare runtime Compose output against golden references instead of relying purely on static code analysis (grep for tokens, read file:line).

## When to load this skill

| Trigger | Load? |
|---|---|
| DS Migration Phase 5 (test gate) or Phase 6 (design audit) | ✅ — validate screenshots after migration |
| Feature pipeline Phase 6 (code review + design audit) for any UI-touching PR | ✅ |
| "add screenshot tests for X screen" | ✅ |
| "verify the light/dark theme looks correct" | ✅ |
| "record new golden screenshots" | ✅ |
| Pure domain/data refactor with no UI changes | ❌ |

## Gradle commands

All commands target the `androidApp` module (the plugin requires `com.android.application`).

| Command | Purpose |
|---|---|
| `./gradlew :androidApp:updateDebugScreenshotTest` | **Record** golden reference PNGs. Run after intentional visual changes. Overwrites existing references. |
| `./gradlew :androidApp:validateDebugScreenshotTest` | **Verify** current UI matches goldens. Run during review/acceptance to detect regressions. Fails if any pixel diff. |

**Report location:** `androidApp/build/reports/screenshotTest/preview/debug/index.html` — visual diff viewer showing expected vs actual vs diff for each failing test.

## Where things live

| Artifact | Path |
|---|---|
| Screenshot test source files | `androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/` |
| Golden reference images | `androidApp/src/screenshotTestDebug/reference/` |
| HTML diff report (generated) | `androidApp/build/reports/screenshotTest/preview/debug/index.html` |

**Golden images are committed to the repo.** They're the visual baseline. When a PR intentionally changes colors/layout, the author runs `update` to re-record goldens and commits the new PNGs alongside the code change. Reviewers can diff the PNGs in the PR to see the visual change.

## Writing a screenshot test

Every test is a `@PreviewTest @Preview @Composable` function in the `screenshotTest` source set. The plugin discovers tests by the `@PreviewTest` annotation.

### Pattern: screen in default state, light + dark

```kotlin
package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

@PreviewTest
@Preview(name = "MyScreen - Light", showBackground = true)
@Composable
fun MyScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        MyScreen(
            state = MyScreenState(),          // default state
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}                     // no-op callback
        )
    }
}

@PreviewTest
@Preview(
    name = "MyScreen - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun MyScreenDarkPreview() {
    FoldioTheme(darkTheme = true) {
        MyScreen(
            state = MyScreenState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}
```

### Key conventions

- **Always wrap in `FoldioTheme(darkTheme = ...)`** — this is how the app renders at runtime. Never use `MaterialTheme` directly.
- **Use the stateless `Screen` composable** (e.g., `LoginScreen`), not the `ScreenRoot` variant (which injects a ViewModel via Koin).
- **Pass default `State()`** — the data class defaults represent the initial screen appearance.
- **Error/loading states go in separate preview files** (`AuthErrorScreenshots.kt`) to keep the baseline clean.
- **One light + one dark preview per screen** as the minimum coverage. Add extra previews for key states (error, loading, success) as needed.
- **File naming:** `{Feature}Screenshots.kt` (e.g., `AuthScreenshots.kt`, `HomeScreenshots.kt`).

### When to add new screenshot tests

- **New screen built:** add light + dark previews immediately.
- **DS migration (DSM track):** verify existing goldens still pass after the migration. If the migration intentionally changes colors, re-record goldens.
- **Visual bug fix:** add a preview that exercises the fixed state if it wasn't previously covered.
- **New DS component:** add isolated component previews (no full-screen scaffold).

## How agents use screenshots

### presentation-dev (Phase 3)

After implementing a new screen or making visual changes:
1. Add `@PreviewTest @Preview` functions for the affected screens
2. Run `./gradlew :androidApp:updateDebugScreenshotTest` to record goldens
3. Commit the goldens alongside the code changes
4. Note in the Phase 3 report: "Screenshot goldens recorded for N screens in light + dark"

### designer (Phase 6 — Figma vs Code visual comparison)

This is the **primary visual verification step** that closes the DSM-001 gap. The designer uses Claude's multimodal vision to compare Figma designs against code screenshots side-by-side.

**Step 1 — Capture Figma screenshots.** For each screen being reviewed, capture the Figma frame via MCP:
- Load `figma:figma-use` skill first (mandatory)
- Call `mcp__figma__get_screenshot` with the node ID from `docs/design-cache/<feature>.md`
- The MCP response contains the rendered Figma frame as an image — you can see it directly

**Step 2 — Read the code screenshot.** Use the `Read` tool on the corresponding golden PNG:
```
Read("androidApp/src/screenshotTestDebug/reference/.../LoginScreenLightPreview_Login - Light_....png")
```
The Read tool presents the PNG visually — you see the actual rendered Compose output.

**Step 3 — Compare both images using your own vision.** You are a multimodal LLM. You can see both the Figma frame and the code screenshot. Compare them across these dimensions:

| Dimension | What to check |
|---|---|
| **Layout structure** | Same component hierarchy? Header, form, buttons in same order? |
| **Colors** | Background, text, button fills, borders match the Figma tokens? |
| **Typography** | Font size, weight, line height look correct? |
| **Spacing** | Padding, margins, gaps between elements consistent? |
| **Component states** | Default/focused/error/disabled states match? |
| **Content** | Placeholder text, labels, button text match? |

**Step 4 — Document the comparison.** For each screen, add a row to the audit:

```markdown
## Figma vs Code visual comparison

| Screen | Theme | Figma node | Code golden | Verdict | Findings |
|---|---|---|---|---|---|
| Login | Light | `309:91` | `LoginScreenLightPreview_...png` | MATCH | Layout, colors, typography all consistent |
| Login | Dark | `1:830` | `LoginScreenDarkPreview_...png` | MATCH | — |
| Register | Light | `309:126` | `RegisterScreenLightPreview_...png` | MISMATCH | Button padding 4dp wider than Figma; text field label is uppercase in code but sentence-case in Figma |
```

**Step 5 — Run automated validation too.** As a cross-check:
```
./gradlew :androidApp:validateDebugScreenshotTest
```
If PASS, the code hasn't drifted from its own golden baseline. If FAIL, something changed since the goldens were recorded — read the HTML diff report.

### acceptance-verifier (Phase 7)

During acceptance verification:
1. Run `./gradlew :androidApp:validateDebugScreenshotTest`
2. Cite the result: "Screenshot test suite: N/N passed" as evidence alongside the existing grep-based checks
3. **Read the designer's Phase 6 Figma-vs-code comparison table.** If the designer flagged any MISMATCH items, verify whether they were addressed in a fix loop or documented as accepted deviations.
4. **Spot-check 2-3 screens yourself.** Read both the Figma screenshot (via MCP `get_screenshot` or from the design cache) and the code golden PNG. Confirm the designer's MATCH/MISMATCH assessment is accurate — this is the independent verification layer.
5. If any tests fail, mark the corresponding acceptance check as FAIL with the HTML report location

### code-reviewer (Phase 6 — code review)

When reviewing a PR with visual changes:
1. Check that golden PNGs were updated (they should appear in the diff)
2. Visually inspect the PNG diffs in the PR to confirm the visual change matches intent
3. If goldens were NOT updated after a visual change, flag as MUST FIX

## Pipeline integration

### DS Migration track (kmp-improvement-pipeline)

**Phase 5 (TEST):** add `./gradlew :androidApp:validateDebugScreenshotTest` to the test gate. If goldens were not updated for intentional visual changes, this will fail — which is correct behavior.

**Phase 6 (REVIEW):** designer's pixel audit now has a concrete artifact — the golden PNGs vs Figma. The designer can cite "golden image at `androidApp/src/screenshotTestDebug/reference/.../LoginScreenLightPreview_Login - Light_....png` matches Figma node `309:91`" instead of just "file:line uses the right token."

**Phase 7 (ACCEPTANCE):** acceptance-verifier cites screenshot validation result as evidence.

### Feature pipeline (kmp-feature-pipeline)

**Phase 3 (CODE):** `presentation-dev` records goldens for any new screens.

**Phase 6 (REVIEW):** same as DSM track — designer validates, code-reviewer checks PNG diffs.

## Limitations

- **Android rendering only.** The plugin uses Android's layoutlib. iOS rendering is not supported. For KMP projects, this is acceptable because Compose Multiplatform renders identically on both platforms (the tokens and layouts are in `commonMain`).
- **No tolerance/threshold.** Tests are binary pass/fail on exact pixel match. Any rendering engine update (AGP, Compose version bump) may require re-recording all goldens.
- **Experimental plugin.** Version `0.0.1-alpha14` — API and behavior may change.
- **No animation capture.** Screenshots are static snapshots of the first frame. Animated transitions are not tested.

## Related skills

- `kmp-visual-comparison` — once goldens exist, use this to compare them against Figma MCP screenshots and live android-cli layout JSON
- `kmp-screen` — defines the 5-file MVVM pattern that produces the stateless `Screen` composable this skill captures
- `kmp-design-system` — DS components can be screenshot-tested in isolation (add to `DesignSystemScreenshots.kt`)
- `kmp-improvement-pipeline` / `kmp-feature-pipeline` — pipeline phases that consume screenshot evidence
