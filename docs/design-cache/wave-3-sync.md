# Wave 3 -- Sync Status Indicator -- Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Spec: `docs/spec-sections/006-multi-device-sync-spec.md`
> Acceptance criteria: `docs/acceptance-criteria/AC-006-multi-device-sync.md`
> Date: 2026-04-16
> Cache Status: FRESH -- spec-driven from existing Figma visual language (Home Screen sync card)

---

## Scope

Design the **sync status indicator** that appears on the FileBrowser screen (and any
other authenticated screen that needs it). Five states:

| State | AC refs |
|---|---|
| `CONNECTING` | AC-006-100, AC-006-015, AC-006-106 |
| `SYNCED` | AC-006-101, AC-006-106 |
| `PAUSED` | AC-006-102, AC-006-103 (Wi-Fi-only variant) |
| `ERROR` | AC-006-104, AC-006-105, REL-003 |
| `OFFLINE` | OFF-001, AC-006-102 (network-down branch of PAUSED) |

Out of scope for Wave 3: notification-surface indicator (AC-006-107 says in-app only),
background-mode behaviour.

---

## Figma Source of Truth

There is no net-new Figma frame authored for this work -- the sync status indicator
is a **new DS component** whose visual language is inherited from two existing frames:

1. **Home Screen sync status card** (authoritative visual pattern)
   - Dark: `7:2` -- shows three states: *All synced*, *Syncing N items*, *Offline*
   - Light: `311:2` -- light mirror of the same three states
   - Direct links:
     - https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=7-2
     - https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=311-2

2. **FileBrowser existing offline banner** (already implemented in `FileBrowserScreen.kt::OfflineBanner`)
   - Warning-amber tinted full-width inline Row, 16dp horizontal / 8dp vertical padding
   - Icon + body text, no action affordance
   - The OFFLINE/PAUSED sync states reuse this banner pattern (see §Decision rationale below)

### Pending Figma tasks (recorded for designer follow-up, not blocking dev)

This cache documents sync-indicator specs at component level so presentation-dev can
build pixel-perfect. When Figma write access returns, the following frames should be
authored under a new page **"Sync Status Indicator"** to back this cache with screenshots:

- [ ] Dark variants: CONNECTING (with spinner), SYNCED pill, PAUSED pill, PAUSED-wifi pill, ERROR pill (with retry), OFFLINE banner
- [ ] Light variants for all five states
- [ ] Transition storyboard showing SYNCED auto-hide timing and error -> retry -> connecting flow
- [ ] Component node IDs to be backfilled into this cache

Tracking: this is the third deferred-Figma-write item alongside
`auth-figma-pending-tasks.md` and `extended-colors-pending-task.md`.

---

## Design Proof (Screenshots)

Screenshots captured from Figma via `get_screenshot` on 2026-04-16. These are the
**reference** patterns the sync indicator component inherits from (not the sync
indicator itself -- which has no dedicated frame yet, see §Pending Figma tasks).

| Reference | Theme | Figma Node | What it establishes |
|---|---|---|---|
| Home -- "Sync status / All synced" card | Dark | `7:2` | Green check + title + label card, `surfaceVariant` bg |
| Home -- "Syncing 3 items..." card | Dark | `7:2` | Animated progress ring (primary color) + title + label card |
| Home -- "Sync status / Offline" card | Dark | `7:2` | Gray cloud-off + title + label card, `offline` color |
| Home -- Offline full-width banner | Dark | `7:2` | Amber warning tint, wifi-off icon, inline body text |
| Home -- all three card states | Light | `311:2` | Light mirror of the three status card variants |

> Re-capture: `get_screenshot(nodeId="<node>", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`

---

## Decision Rationale -- Indicator Placement

Three candidate placements were considered:

| Placement | Pros | Cons | Verdict |
|---|---|---|---|
| App-bar subtitle (2-line top bar) | Minimal visual footprint | Center-aligned top bar doesn't support subtitle; clashes with breadcrumb | REJECTED |
| Banner below top bar, above file list | Consistent with existing `OfflineBanner`; one component to reuse | Always-visible banner is noisy on happy path | PARTIAL (see compromise) |
| Pill chip inline next to breadcrumb / after top bar | Subtle, non-blocking, can auto-hide | New component to build | ACCEPTED for ambient states |

**Chosen approach: hybrid "chip for ambient, banner for actionable".**

- `CONNECTING` / `SYNCED` / `PAUSED` (Wi-Fi) -> **small pill chip** inline below the top
  bar, left-aligned, 28dp tall. `SYNCED` auto-hides after 3 s; `CONNECTING` is
  transient and always short-lived; `PAUSED` stays until Wi-Fi returns.
- `ERROR` / `OFFLINE` -> **full-width banner** reusing the existing `OfflineBanner`
  pattern. `ERROR` banner adds a "Retry" text action on the right (AC-006-105); the
  `OFFLINE` case continues to use the existing warning-amber banner verbatim (see
  §Interaction with existing OfflineBanner below).

This keeps the happy path visually clean (pill disappears 3 s after SYNCED), gives
actionable states (`ERROR` / `OFFLINE`) the full-width prominence + retry affordance
they need per AC-006-105 and REL-003, and avoids bolting a second row onto the
existing `CenterAlignedTopAppBar` which already centers the folder name.

### Interaction with existing `OfflineBanner`

`FileBrowserScreen.kt` already renders an amber "You're offline -- showing cached
files" banner when `state.isOffline` is true (device-level connectivity from
`ConnectivityObserver`). Sync-state `OFFLINE` is the exact same condition
expressed through the sync subsystem. **Dev must not render both banners.** Merge
rule (in `FileBrowserScreen` composition):

```
1. If state.isOffline  -> render OfflineBanner (current amber banner, AC-002 behaviour)
2. Else if syncState == ERROR    -> render SyncErrorBanner (amber, with Retry action)
3. Else if syncState in { CONNECTING, SYNCED-transient, PAUSED } -> render SyncStatusPill
4. Else (syncState == SYNCED after 3 s timeout) -> render nothing
```

Network offline takes precedence because it is the underlying cause; showing a
separate "sync offline" chip on top of "you're offline" is redundant noise.

---

## Design Tokens (to be consumed by the component)

All tokens already exist in `FoldioTheme` -- **no new colors, no new typography, no new
spacing values are required**. This is deliberate: the indicator inherits the file-management
palette 1:1 so it composes cleanly with the FileBrowser.

### Colors

| Sync State | Icon + accent | Background | Text | Source tokens |
|---|---|---|---|---|
| CONNECTING | `colorScheme.primary` (`#4F8EF7`) | `colorScheme.surfaceVariant` | `colorScheme.onSurface` | Matches Home "Syncing..." ring |
| SYNCED | `ColorScheme.extended.success` (`#23C55E`) | `colorScheme.surfaceVariant` | `colorScheme.onSurface` | Matches Home "All synced" check |
| PAUSED | `ColorScheme.extended.offline` (`#6B7280`) | `colorScheme.surfaceVariant` | `colorScheme.onSurface` | Neutral gray, not warning |
| PAUSED (Wi-Fi gate) | `ColorScheme.extended.offline` (`#6B7280`) | `colorScheme.surfaceVariant` | `colorScheme.onSurface` | Same color, distinct copy |
| ERROR | `ColorScheme.extended.warning` (`#F5A623`) | `warning.copy(alpha = 0.15f)` | `colorScheme.onSurface` | Matches existing OfflineBanner tinting |
| OFFLINE (defer to OfflineBanner) | `ColorScheme.extended.warning` | `warning.copy(alpha = 0.15f)` | `colorScheme.onSurface` | Unchanged -- reuse existing OfflineBanner |

**Alpha rule for banner tint:** follow the established 0.15f warning alpha from
`OfflineBanner` (line 348 of `FileBrowserScreen.kt`). Do not introduce a new alpha.

**Dark vs Light:** all tokens above already resolve correctly per-theme through
`MaterialTheme.colorScheme.*` and `ColorScheme.extended.*`. No per-theme override
code required -- the theme system handles it.

### Typography

| Element | Token | Size/Weight |
|---|---|---|
| Pill label text | `MaterialTheme.typography.labelMedium` | 12sp / Medium 500 |
| Banner body text | `MaterialTheme.typography.bodySmall` | 13sp / Regular 400 -- matches existing OfflineBanner |
| Banner action label ("Retry") | `MaterialTheme.typography.labelLarge` | 15sp / SemiBold 600 -- same as dialog button labels |

### Spacing

| Where | Value | Token |
|---|---|---|
| Pill horizontal padding | 12dp | `FoldioSpacing.smMd` |
| Pill vertical padding | 6dp | hard-coded (no 6dp token; acceptable one-off for chip height) |
| Pill icon-to-text gap | 6dp | hard-coded (matches chip internals) |
| Pill margin below top bar | 8dp top, 16dp start | `FoldioSpacing.sm` + `FoldioSpacing.md` |
| Banner horizontal padding | 16dp | `FoldioSpacing.md` -- matches OfflineBanner |
| Banner vertical padding | 8dp | `FoldioSpacing.sm` -- matches OfflineBanner |
| Banner icon-to-text gap | 8dp | `FoldioSpacing.sm` -- matches OfflineBanner |

### Shape

| Element | Radius | Token |
|---|---|---|
| Pill chip | Fully rounded (pill shape) | `CircleShape` -- matches M3 chip default |
| Banner | 0dp (flush full-width) | none (current OfflineBanner is flush) |

### Icons (Material Icons -- already available in project)

| State | Icon | Material name |
|---|---|---|
| CONNECTING | `Icons.Default.Sync` (rotated) OR `CircularProgressIndicator` | Use `CircularProgressIndicator` -- cleaner animation, matches Home ring |
| SYNCED | `Icons.Default.CheckCircle` | filled green check |
| PAUSED | `Icons.Default.Pause` | |
| PAUSED (Wi-Fi) | `Icons.Default.Wifi` OR `Icons.Default.PauseCircle` | Prefer `PauseCircle` -- distinguishes intent; Wi-Fi icon is ambiguous |
| ERROR | `Icons.Default.ErrorOutline` | open warning -- distinguishes from destructive-Delete's filled Error |
| OFFLINE | `Icons.Default.WifiOff` (already used in OfflineBanner) | -- |

---

## Component Specs

### 1. `FoldioSyncStatusPill` (new DS component)

**File path (for dev):**
`composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioSyncStatusPill.kt`

**Layout:**
```
Row (Modifier.padding(start = 16.dp, top = 8.dp).clip(CircleShape)
        .background(surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp)) {
    [icon: 14dp, tinted with state color]
    Spacer(6.dp)
    Text(labelMedium, onSurface)
}
```

**Per-state specs:**

| State | Icon widget | Label text |
|---|---|---|
| CONNECTING | `CircularProgressIndicator(size = 14dp, strokeWidth = 1.5dp, color = primary)` | "Connecting..." |
| SYNCED (transient, 3 s) | `Icon(CheckCircle, size = 14dp, tint = extended.success)` | "Synced" |
| PAUSED | `Icon(Pause, size = 14dp, tint = extended.offline)` | "Sync paused" |
| PAUSED (Wi-Fi gate) | `Icon(PauseCircle, size = 14dp, tint = extended.offline)` | "Sync paused (Wi-Fi only)" |

**Dimensions:**
- Height: 28dp (= 14dp icon + 2 * 6dp vertical padding + rounding)
- Width: `wrapContentWidth()`
- Corner radius: fully rounded (`CircleShape`)

**Animation:**
- `CONNECTING` spinner: `CircularProgressIndicator` default rotation (1 cycle / ~1333 ms, M3 default)
- `SYNCED` auto-hide: after 3 s of being in SYNCED state, the pill `AnimatedVisibility`
  fades + shrinks out over 200 ms. Use
  `AnimatedVisibility(visible = shouldShow, enter = fadeIn(tween(200)), exit = fadeOut(tween(200)) + shrinkVertically())`.
  Re-shows immediately on any subsequent non-SYNCED transition.
- State transitions: use `AnimatedContent` on the state value so icon + label crossfade
  over 200 ms (avoid visible pop between CONNECTING -> SYNCED).

**API sketch (stateless, per DS rules):**
```kotlin
@Composable
fun FoldioSyncStatusPill(
    state: SyncIndicatorState,   // sealed: Connecting | Synced | Paused | PausedWifi | Hidden
    modifier: Modifier = Modifier,
)
```
The VM is responsible for the 3 s SYNCED -> Hidden debounce -- **not** the component.
Component stays pure (per `feedback_no_remember_in_ds_components`).

### 2. `FoldioSyncErrorBanner` (new DS component)

**File path (for dev):**
`composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioSyncErrorBanner.kt`

**Layout:** same skeleton as existing `OfflineBanner` but with a trailing text button.

```
Row (fillMaxWidth, background = warning.copy(alpha = 0.15f),
     padding = horizontal 16dp / vertical 8dp, verticalAlignment = CenterVertically) {
    Icon(ErrorOutline, size = 20dp, tint = extended.warning)
    Text("Sync error", bodySmall, onSurface, padding start = 8dp, weight = 1f)
    TextButton("Retry", onClick = onRetry)  // labelLarge, primary color
}
```

**Per-state copy:**

| Condition | Message |
|---|---|
| First error (during backoff retries) | "Sync error" (pill) -- use `FoldioSyncStatusPill` in a PAUSED-like variant |
| After all backoff retries exhausted (AC-006-104) | "Sync error. Tap Retry to reconnect." with Retry button |

Decision: the **banner** only appears for the terminal ERROR (backoff exhausted, manual
recovery required). Transient errors during exponential backoff are represented by the
`CONNECTING` pill (the user sees "Connecting..." flicker as each attempt runs). This
aligns with AC-006-015 (indicator shows "connecting" during backoff) and AC-006-104
(separate "failed" state only after backoff exhausted).

**API sketch:**
```kotlin
@Composable
fun FoldioSyncErrorBanner(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
)
```

### 3. Reuse of existing `OfflineBanner`

Already implemented in `FileBrowserScreen.kt` (private composable, lines 343-365).
**No changes required for Wave 3.** When the device is offline at the network layer,
this banner takes precedence over any sync pill (see merge rule above).

**Refactor note for Wave 3 dev (non-blocking):** if the dev is already modifying
`FileBrowserScreen` for sync integration, consider promoting `OfflineBanner` to a
public DS component at
`core/designsystem/components/FoldioOfflineBanner.kt` since it will also be needed
on other screens (Search, Recents) once Wave 3 exposes sync state app-wide. Not
required for Wave 3 functional completeness.

---

## State -> Copy Mapping (string resources)

All user-facing copy must go through `stringResource` per
`feedback_presentation_patterns`. Add to `strings.xml`:

```xml
<string name="sync_status_connecting">Connecting\u2026</string>
<string name="sync_status_synced">Synced</string>
<string name="sync_status_paused">Sync paused</string>
<string name="sync_status_paused_wifi">Sync paused (Wi-Fi only)</string>
<string name="sync_status_error">Sync error</string>
<string name="sync_status_error_body">Sync error. Tap Retry to reconnect.</string>
<string name="sync_status_retry">Retry</string>
<!-- OFFLINE uses existing offline_banner_message -->
```

---

## Transition Flow (spec-driven)

The presentation-dev should implement these transitions in the `FileBrowserViewModel`
(or a dedicated `SyncStatusObserver`), **not** in the component:

```
AC-006-100  app launch                       -> CONNECTING (pill)
AC-006-101  first heartbeat/event received   -> SYNCED (pill, auto-hide after 3 s)
AC-006-102  network drops                    -> if state.isOffline: OFFLINE banner (existing)
                                                else:             PAUSED (pill)
AC-006-103  Wi-Fi gate active on mobile data -> PAUSED-wifi (pill)
AC-006-015  reconnect backoff (1->2->4->8 s) -> CONNECTING (pill, held until reconnected)
AC-006-104  backoff exhausted                -> ERROR (banner, with Retry button)
AC-006-105  Retry tapped                     -> CONNECTING (pill), reset backoff
AC-006-106  connectivity returns             -> PAUSED -> CONNECTING -> SYNCED (automatic)
```

---

## Accessibility

| Element | A11y requirement |
|---|---|
| Pill | `Modifier.semantics { contentDescription = "Sync status: <label>" }` so a screen reader announces the state on each transition |
| Banner Retry button | `contentDescription = "Retry sync"`; `Role.Button` |
| CONNECTING spinner | Icon has `contentDescription = null` (decorative) -- state is announced through the adjacent Text |
| Color contrast | All text uses `onSurface` (primary text color) on `surfaceVariant` or `warning.copy(alpha = 0.15f)` -- both verified >= 4.5:1 in the existing auth light-theme audit |
| Motion preferences | Respect `LocalAccessibilityManager` -- if `animationsEnabled == false` skip the SYNCED fade-out and just set visibility. (Optional for Wave 3; nice-to-have.) |

---

## Presentation-Dev Integration Notes

1. **Where the pill renders:** in `FileBrowserScreen.kt`, inside the existing
   `Column` between `OfflineBanner` and `FoldioBreadcrumb` (lines 150-165). Render
   conditionally per the merge rule above.

2. **State source:** `FileBrowserViewModel` must expose a `syncState: StateFlow<SyncIndicatorState>`
   driven by `SyncRepository.syncStatus` (defined in the wave-3 spec for AC-006-141).
   The 3 s SYNCED auto-hide is VM-owned (use `stateIn` with a timeout or a `debounce(3.seconds)`
   style transformer). **Do not** `remember { mutableStateOf }` in the composable.

3. **Keep the component stateless:** per `feedback_no_remember_in_ds_components`,
   the DS component receives the current `SyncIndicatorState` and renders it. All
   timers and state transitions live in the VM/repository.

4. **Do not add a duplicate offline banner:** the existing `OfflineBanner` triggered
   by `state.isOffline` stays as-is. The sync subsystem's `OFFLINE` state is a
   no-op at the UI layer because the device-connectivity banner already covers it.

5. **Durations:** use `kotlin.time.Duration` per
   `feedback_presentation_patterns` (`3.seconds` not `3_000L`).

---

## Files Touched (for presentation-dev planning)

| File | Action |
|---|---|
| `core/designsystem/components/FoldioSyncStatusPill.kt` | CREATE |
| `core/designsystem/components/FoldioSyncErrorBanner.kt` | CREATE |
| `filemanagement/presentation/browser/FileBrowserScreen.kt` | MODIFY -- wire pill/banner into the Column, merge rule with existing OfflineBanner |
| `filemanagement/presentation/browser/FileBrowserState.kt` | MODIFY -- add `syncState: SyncIndicatorState` field |
| `filemanagement/presentation/browser/FileBrowserViewModel.kt` | MODIFY -- observe `SyncRepository.syncStatus`, apply 3 s SYNCED debounce |
| `composeApp/src/commonMain/composeResources/values/strings.xml` | MODIFY -- add 7 new sync strings |

No changes required to: `FoldioColors.kt`, `FoldioTypography.kt`, `FoldioShapes.kt`,
`FoldioSpacing.kt`. All tokens already exist.

---

## Test Coverage Expectations

The presentation-dev wave-3 work should include `FoldioSyncStatusPill` and
`FoldioSyncErrorBanner` in the screenshot-test suite at:

`composeApp/src/androidUnitTest/kotlin/com/plcoding/foldio/core/designsystem/components/`

Golden screenshots per state:
- `sync_pill_connecting_dark.png`, `sync_pill_connecting_light.png`
- `sync_pill_synced_dark.png`, `sync_pill_synced_light.png`
- `sync_pill_paused_dark.png`, `sync_pill_paused_light.png`
- `sync_pill_paused_wifi_dark.png`, `sync_pill_paused_wifi_light.png`
- `sync_error_banner_dark.png`, `sync_error_banner_light.png`

Per `feedback_paging3_screenshot_limitation`, goldens should be captured on the
isolated DS component, not through the full `FileBrowserScreen` (which uses
`collectAsLazyPagingItems` and will always render LoadState.Loading on first frame).

---

## Summary

- **States covered:** 5 (CONNECTING, SYNCED, PAUSED, PAUSED-wifi, ERROR) + OFFLINE deferred to existing OfflineBanner
- **New DS components:** 2 (`FoldioSyncStatusPill`, `FoldioSyncErrorBanner`)
- **New design tokens:** 0 -- all colors/typography/spacing already in FoldioTheme
- **Figma node IDs:** no dedicated sync-indicator frames exist yet (Figma write blocked);
  design cache above is spec-level, backed by Home Screen sync card reference
  (`7:2` dark, `311:2` light)
- **Figma pending task:** author "Sync Status Indicator" page with 5 states x 2 themes
  once designer has write access; backfill node IDs into this cache afterwards
