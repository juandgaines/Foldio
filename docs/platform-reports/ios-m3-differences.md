# iOS Material 3 Platform Differences Report

**Project:** Foldio (KMP + Compose Multiplatform)
**CMP Version:** 1.10.3 | **Kotlin:** 2.3.20 | **Material3:** 1.10.0-alpha05
**Date:** 2026-04-09
**Author:** ios-dev agent

---

## Project State

The design system files listed in the task specification (`FoldioColors.kt`, `FoldioTypography.kt`, `FoldioSpacing.kt`, `FoldioTheme.kt`, `FoldioButtons.kt`, `FoldioTextFields.kt`, `FoldioScaffold.kt`, `FoldioStateComponents.kt`, `FoldioLayoutHelpers.kt`) have not been created yet. The project is in early setup (Wave 0 infrastructure). This report analyzes the **planned** design system patterns as defined in the `kmp-design-system` skill examples, the current `App.kt` scaffold, and the `MainViewController.kt` iOS entry point against known Compose Multiplatform iOS behaviors.

The current codebase consists of:
- `composeApp/src/commonMain/.../App.kt` -- a demo composable using `MaterialTheme` with `safeContentPadding()`
- `composeApp/src/iosMain/.../MainViewController.kt` -- `ComposeUIViewController { App() }`
- `iosApp/.../ContentView.swift` -- SwiftUI wrapper with `.ignoresSafeArea()`

---

## 1. Dark Mode Detection

### Current State
`App.kt` uses bare `MaterialTheme` without explicitly checking `isSystemInDarkTheme()`. The planned pattern (from `kmp-design-system/examples/theming.md`) calls `isSystemInDarkTheme()` to select between `lightColorScheme()` and `darkColorScheme()`.

### iOS Behavior
Compose Multiplatform's `isSystemInDarkTheme()` on iOS reads `UITraitCollection.current.userInterfaceStyle` internally. As of CMP 1.10.x, this works correctly and responds to system-level dark mode changes including Control Center toggles. No explicit iOS wiring through `UITraitCollection` is needed -- CMP handles the bridge.

### Issue
The current `App.kt` does not call `isSystemInDarkTheme()` at all. When the design system is built, it must explicitly branch on this value. The default `MaterialTheme` without color scheme arguments uses the library defaults which do not respond to system dark mode.

### Recommendation
When building `FoldioTheme.kt`, follow the planned pattern exactly: call `isSystemInDarkTheme()` and pass the result to select the color scheme. No iOS-specific `actual` is needed -- CMP handles this in `commonMain`.

### Priority: SHOULD FIX
This will be addressed naturally when the design system is built. No iOS-specific workaround needed.

---

## 2. Safe Area / Notch Handling

### Current State
`App.kt` uses `Modifier.safeContentPadding()` which applies safe area insets on iOS (notch, Dynamic Island, home indicator). The SwiftUI wrapper in `ContentView.swift` uses `.ignoresSafeArea()` on the `ComposeView`, which is the correct pattern -- it hands safe area management entirely to Compose.

The planned `AppScaffold` uses `contentWindowInsets = WindowInsets.systemBars` which translates to iOS safe area insets via CMP's inset mapping.

### iOS Behavior
CMP maps iOS safe area insets (`UIEdgeInsets` from `safeAreaInsets`) to Compose's `WindowInsets` system. This correctly accounts for:
- **Notch / Dynamic Island:** top safe area inset
- **Home indicator:** bottom safe area inset
- **Landscape mode:** left/right safe area insets on notched devices

The mapping works because `ComposeUIViewController` reads the iOS view controller's safe area insets and exposes them as `WindowInsets.safeArea` / `WindowInsets.systemBars`.

### Issue
The `.ignoresSafeArea()` in `ContentView.swift` is correct and necessary -- without it, SwiftUI would apply its own safe area padding on top of what Compose handles internally, causing doubled insets. However, this requires that every screen in Compose properly applies safe area insets via `Scaffold` or manual `WindowInsets` padding. A composable that forgets to account for insets will render under the notch/home indicator.

One edge case: when using `ModalBottomSheet` (from the planned `AppBottomSheet`), the bottom sheet on iOS may not correctly account for the home indicator safe area in all CMP versions. The sheet content can sit behind the home indicator.

### Recommendation
1. Keep `.ignoresSafeArea()` on the SwiftUI side -- this is correct.
2. Ensure `FoldioScaffold` always applies `WindowInsets.systemBars` (the planned `AppScaffold` already does this).
3. For `ModalBottomSheet`, add explicit bottom padding equal to `WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()` inside the sheet content to guard against home indicator overlap.
4. Test on devices with Dynamic Island (iPhone 14 Pro+) and older notch devices (iPhone X-13) to verify top inset is correct.

### Priority: CRITICAL
Incorrect safe area handling causes content to render behind the notch or home indicator, which is immediately visible to users.

---

## 3. Text Rendering

### Current State
The planned typography (from `kmp-design-system/examples/theming.md`) uses `MaterialTheme.typography` without specifying explicit `fontFamily`. The `App.kt` demo also uses default Material typography.

### iOS Behavior
CMP on iOS uses Skia for text rendering, NOT CoreText. This means:
- **Font selection:** When no `fontFamily` is specified, CMP uses the system default which on iOS resolves to **San Francisco** (SF Pro). This is correct and matches native iOS apps.
- **Text metrics:** Skia's text shaping differs subtly from CoreText. Line heights, character spacing (kerning), and word wrapping may produce slightly different results than native SwiftUI/UIKit text rendering. The differences are typically 1-2 pixels and generally not user-visible.
- **Emoji rendering:** Skia renders emoji from the system font (Apple Color Emoji on iOS). This works correctly.
- **Dynamic Type:** CMP does NOT respond to iOS Dynamic Type (accessibility text size) settings. Users who have enlarged text system-wide will see default-sized text in the CMP app.

### Issue
The lack of Dynamic Type support is the main concern. iOS users who rely on accessibility text scaling will not benefit from it in the Compose UI. This affects accessibility compliance.

Kerning and line height differences between Skia and CoreText are negligible for most UI but could cause misalignment in pixel-perfect designs, particularly in dense list layouts where text truncation depends on exact measurements.

### Recommendation
1. No explicit `fontFamily` is needed -- the default correctly resolves to San Francisco on iOS.
2. For Dynamic Type support, implement a custom `expect`/`actual` in `iosMain` that reads `UIApplication.shared.preferredContentSizeCategory` and maps it to Compose `TextStyle` scale factors. Apply these in the `FoldioTypography` builder. This is a significant effort and should be a separate task.
3. When the design system is built, test text-heavy screens (file lists, detail views) on iOS to verify truncation and wrapping match the Figma designs. Adjust `lineHeight` or `letterSpacing` overrides in `FoldioTypography` if needed.

### Priority: SHOULD FIX (Dynamic Type), NICE TO HAVE (text metrics fine-tuning)

---

## 4. Scroll Behavior

### Current State
No scrollable content exists beyond `App.kt`'s basic `Column`. The planned screens use `LazyColumn` (for file/folder lists) and `verticalScroll(rememberScrollState())` (for form screens).

### iOS Behavior
CMP on iOS implements scroll physics through Skia/Compose's own scroll system:
- **Rubber-banding (bounce):** As of CMP 1.7+, iOS-style bounce/rubber-band overscroll is supported on iOS targets. The `LazyColumn` and `ScrollState`-based scrollables will exhibit native iOS bounce behavior by default.
- **Scroll momentum:** CMP implements fling with deceleration that approximates iOS behavior but may feel slightly different from native UIScrollView momentum. The deceleration curve is similar but not identical.
- **Overscroll indication:** On Android, Material3 uses a stretch/glow overscroll effect. On iOS, CMP uses the bounce effect. This platform differentiation is handled automatically.
- **Scroll-to-dismiss:** Scrolling to dismiss (e.g., pull-to-refresh or scroll-to-dismiss on bottom sheets) uses CMP's gesture system which may feel slightly less fluid than native `UIScrollView` equivalents.

### Issue
The scroll physics are "close enough" for most users but power users accustomed to the precise feel of native UIKit scrolling may notice the difference. This is a fundamental CMP limitation that cannot be fixed at the app level.

`RefreshIndicator` (pull-to-refresh) in Material3 CMP renders as a Material-style circular spinner, not the native iOS spinner. This is visually non-native.

### Recommendation
1. No action needed for basic scrolling -- CMP handles iOS bounce automatically.
2. If pull-to-refresh is implemented, accept the Material spinner appearance or build a custom iOS-style refresh indicator using `expect`/`actual` with `UIRefreshControl` bridging (high effort, defer to Wave 5 polish).
3. Test scroll performance on older devices (iPhone XR / SE) with 100+ item lists to verify jank-free scrolling per the performance spec.

### Priority: NICE TO HAVE
The scroll behavior is acceptable out of the box. Polish can happen in Wave 5.

---

## 5. Keyboard Handling

### Current State
No text fields exist yet. The planned `AppTextField` and `PasswordTextField` use `TextFieldState` with `KeyboardOptions` for keyboard type hints. The planned `AppScaffold` uses `WindowInsets.systemBars`.

### iOS Behavior
CMP handles keyboard avoidance on iOS through the `WindowInsets.ime` API:
- **Keyboard appearance:** When a `TextField` gains focus, iOS presents its system keyboard. CMP detects the keyboard frame via `UIResponder` notifications and exposes it as `WindowInsets.ime`.
- **Automatic avoidance:** `Scaffold` with `contentWindowInsets = WindowInsets.systemBars` does NOT automatically include IME insets. The content behind the keyboard will be obscured unless the screen explicitly accounts for IME.
- **Manual handling:** Screens with text fields need to use `WindowInsets.ime` padding or wrap content in a scrollable container so the focused field scrolls above the keyboard.

### Issue
The planned `AppScaffold` uses `WindowInsets.systemBars` only. Text input screens (login, registration, search, file rename) will have their input fields hidden behind the iOS keyboard unless they either:
1. Add `imePadding()` modifier to the content, or
2. Wrap content in a scrollable layout (which the planned login/register screens do via `verticalScroll`)

For scrollable screens, the keyboard will push content up naturally if the scroll container accounts for IME insets. For non-scrollable screens, this is a problem.

Additionally, iOS keyboard dismissal behavior differs: iOS users expect to tap outside a text field to dismiss the keyboard. CMP does not provide this by default -- the keyboard stays up until focus is explicitly cleared.

### Recommendation
1. When building `FoldioScaffold`, consider using `WindowInsets.systemBars.union(WindowInsets.ime)` as the default `contentWindowInsets` so all screens get automatic keyboard avoidance.
2. Alternatively, add `Modifier.imePadding()` to the content lambda in `FoldioScaffold`.
3. Add a `Modifier.pointerInput` tap detector at the scaffold level that clears focus (and thus dismisses the keyboard) when tapping outside text fields:
   ```kotlin
   Modifier.pointerInput(Unit) {
       detectTapGestures { focusManager.clearFocus() }
   }
   ```
4. Test keyboard behavior on every screen with text input, both portrait and landscape.

### Priority: CRITICAL
Hidden text fields behind the keyboard make the app unusable for login/registration flows.

---

## 6. Navigation Gestures

### Current State
No navigation is implemented yet. The planned pattern uses Jetbrains Compose Navigation with `NavHost` and typed routes. The `MainViewController.kt` uses `ComposeUIViewController` directly.

### iOS Behavior
CMP on iOS does not provide native iOS swipe-back (edge swipe from left) gesture by default. The `NavHost` uses Compose's own navigation system which does not integrate with `UINavigationController`'s interactive pop gesture recognizer.

As of CMP 1.10.x:
- **No swipe-back:** Screen transitions within `NavHost` do not support the iOS left-edge swipe gesture out of the box.
- **Transition animations:** `NavHost` uses Compose animation APIs. Default transitions are typically fade/slide, not the native iOS push/pop animation.
- **Predictive back:** Android supports predictive back gesture. iOS has no equivalent CMP API.

### Issue
iOS users have strong muscle memory for the swipe-back gesture. Its absence makes navigation feel foreign. This is one of the most commonly reported UX issues in CMP iOS apps.

### Recommendation
1. **Short-term:** Accept Material-style navigation transitions. The app will feel like a Material Design app on iOS, which is a deliberate trade-off of using CMP with shared UI.
2. **Medium-term:** Add a custom edge-swipe gesture detector in `iosMain` that triggers `navController.navigateUp()`. This can be done via a platform-specific `Modifier` using `pointerInput` to detect left-edge drag gestures. Implementation example:
   ```kotlin
   // In iosMain
   actual fun Modifier.platformBackGesture(onBack: () -> Unit): Modifier
   ```
3. **Long-term:** Monitor CMP releases for native iOS navigation gesture support. JetBrains has this on their roadmap.
4. Consider adding a visible back button in the top app bar for all detail screens to ensure navigation is always discoverable.

### Priority: SHOULD FIX
The absence of swipe-back is noticeable but not blocking. A visible back button mitigates the issue.

---

## 7. Haptic Feedback

### Current State
No haptic feedback is implemented. The planned button components (`PrimaryButton`, etc.) use Material3 `Button` which does not include haptic feedback by default.

### iOS Behavior
CMP does not bridge to iOS haptic feedback APIs (`UIImpactFeedbackGenerator`, `UISelectionFeedbackGenerator`, `UINotificationFeedbackGenerator`). Button taps, long presses, and other interactions produce no haptic feedback on iOS through CMP.

Native iOS apps provide subtle haptic feedback on many interactions (toggles, selections, destructive actions). Its absence makes the app feel less responsive.

### Recommendation
1. Create an `expect`/`actual` HapticFeedback provider:
   ```kotlin
   // commonMain
   expect class HapticFeedbackProvider {
       fun impact(style: HapticStyle)
       fun selection()
       fun notification(type: HapticNotificationType)
   }
   
   // iosMain
   actual class HapticFeedbackProvider {
       private val impactLight = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
       // ...
   }
   ```
2. Wire it into button `onClick` callbacks for primary actions and destructive actions.
3. Provide it via Koin so it can be injected where needed.
4. Defer this to Wave 5 polish unless haptic feedback is in the design spec.

### Priority: NICE TO HAVE
Enhances the feel of the app but is not functionally required.

---

## 8. Status Bar

### Current State
`MainViewController.kt` creates a `ComposeUIViewController` with no status bar configuration. The SwiftUI wrapper does not set `preferredStatusBarStyle`. `App.kt` uses `MaterialTheme` without any status bar styling.

### iOS Behavior
The status bar style (light/dark content) on iOS is controlled by the view controller's `preferredStatusBarStyle` property. `ComposeUIViewController` does not automatically update this based on the Compose theme's dark/light mode.

This means:
- In light mode with a light background, the status bar text may be dark (correct).
- In dark mode with a dark background, the status bar text may remain dark (incorrect -- invisible text on dark background).

The behavior depends on the iOS system settings and the `Info.plist` `UIStatusBarStyle` / `UIViewControllerBasedStatusBarAppearance` configuration.

### Issue
Without explicit status bar management, switching between light and dark mode may result in unreadable status bar content. This is especially problematic on screens with colored headers (like the planned `TwoToneSurface`).

### Recommendation
1. Set `UIViewControllerBasedStatusBarAppearance = YES` in `Info.plist`.
2. Create a custom `UIViewController` subclass that wraps `ComposeUIViewController` and overrides `preferredStatusBarStyle`:
   ```swift
   class FoldioViewController: UIViewController {
       private lazy var composeVC = MainViewControllerKt.MainViewController()
       
       override var preferredStatusBarStyle: UIStatusBarStyle {
           return traitCollection.userInterfaceStyle == .dark ? .lightContent : .darkContent
       }
       
       override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
           super.traitCollectionDidChange(previousTraitCollection)
           setNeedsStatusBarAppearanceUpdate()
       }
   }
   ```
3. Alternatively, expose a callback from Compose to Swift that signals the current theme, and update the status bar style accordingly.
4. For colored screen headers, consider using `SystemBarColor` expect/actual or similar per-screen status bar configuration.

### Priority: SHOULD FIX
Invisible status bar text in dark mode is a usability issue that affects readability.

---

## 9. Component Feel (Material 3 on iOS)

### Current State
All planned components are Material 3 style (buttons, text fields, dialogs, bottom sheets, FABs). This is intentional for code sharing but creates a non-native feel on iOS.

### Issue Breakdown

#### 9a. Bottom Navigation Bar Height
- **Material 3:** `NavigationBar` is 80dp tall with label.
- **iOS native:** `UITabBar` is 49pt (83pt with safe area on notched devices).
- **Impact:** Minimal -- the heights are similar. Material3's `NavigationBar` will feel acceptable.
- **Priority:** NICE TO HAVE

#### 9b. TextField Cursor and Selection Handles
- **Material 3:** Cursor is a vertical bar with Material3 primary color. Selection handles are Material-style (teardrop shape).
- **iOS native:** Cursor is a thin blue bar. Selection handles are circular dots with a selection highlight.
- **Impact:** Noticeable to observant users. The text selection and cursor will look "Android-like". CMP renders its own cursor/selection since it uses Skia, not native text rendering.
- **Priority:** NICE TO HAVE -- no practical fix short of using native text fields via `UIViewRepresentable` bridge.

#### 9c. Button Press Feedback
- **Material 3:** Ripple effect on press (ink splash animation).
- **iOS native:** Opacity reduction (highlight) on press.
- **Impact:** The ripple effect is one of the most recognizable "Android" visual cues. iOS users will immediately notice it. As of CMP 1.7+, there is built-in support for platform-specific indication. Check if `LocalIndication` provides iOS-appropriate feedback.
- **Recommendation:** Investigate `Indication` customization. CMP 1.10.x may provide a cupertino-style press indication on iOS targets. If not, create a custom `Indication` that uses opacity change instead of ripple:
  ```kotlin
  // In iosMain
  actual val platformIndication: Indication = AlphaIndication(pressedAlpha = 0.7f)
  ```
- **Priority:** SHOULD FIX -- ripple on iOS is a strong "this is not native" signal.

#### 9d. Alert Dialogs
- **Material 3:** `AlertDialog` renders as a centered card with Material styling (rounded corners, elevation shadow, Material typography).
- **iOS native:** `UIAlertController` renders as a translucent blurred card with SF-style buttons.
- **Impact:** Material dialogs are functional but feel non-native. iOS users expect the system alert style for confirmations and destructive actions.
- **Recommendation:** For critical system-level dialogs (delete account, permission requests), consider using `expect`/`actual` to show native `UIAlertController` on iOS:
  ```kotlin
  // commonMain
  expect fun showPlatformAlert(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit)
  
  // iosMain -- use UIAlertController via UIApplication.shared.keyWindow
  ```
  Keep Material3 `AlertDialog` for in-app UI dialogs (filter selection, settings) where native feel is less critical.
- **Priority:** SHOULD FIX for destructive/system dialogs, NICE TO HAVE for others.

---

## 10. Performance

### Current State
The app uses CMP 1.10.3 which renders via Skia on iOS (Metal backend). The framework binary is configured as `isStatic = true` in `build.gradle.kts`.

### iOS Behavior
CMP's Skia rendering on iOS:
- **Metal backend:** CMP 1.7+ uses Metal for GPU-accelerated rendering on iOS. This is performant and well-optimized.
- **Static framework:** The `isStatic = true` configuration means no dynamic linking overhead at launch.
- **Shadow rendering:** Material 3 elevation shadows are rendered by Skia. Complex shadow hierarchies (nested cards with elevation) can cause performance overhead compared to CALayer shadows used by native iOS.
- **Animation frame rate:** CMP targets 60fps on standard displays and 120fps on ProMotion displays (iPhone 13 Pro+). The display link integration works correctly.
- **Launch time:** The Kotlin/Native runtime + Compose initialization adds to cold start time. Typical overhead is 200-500ms compared to a native SwiftUI app. This is generally acceptable for a file management app.
- **Memory:** Skia rendering uses GPU memory for surface caches. Complex screens with many image thumbnails (file browser with 100+ items) need careful memory management.

### Issue
The main performance concerns for Foldio's use case:
1. **Thumbnail-heavy file lists:** Loading 100+ file thumbnails in `LazyColumn` with shadows and rounded corners per item can cause frame drops. The spec requires "jank-free scrolling on 100+ items."
2. **Shadow overdraw:** If every file card has elevation shadow, the Skia shadow rendering can accumulate. Material3's `tonalElevation` (which uses color instead of shadow) is more performant than `shadowElevation`.
3. **Image loading:** CMP does not have built-in image caching equivalent to Coil (Android) or SDWebImage (iOS). A KMP image loading library (Coil 3 KMP, Kamel) is needed.

### Recommendation
1. Use `tonalElevation` instead of `shadowElevation` on list items to avoid shadow overdraw.
2. Use Coil 3 KMP or equivalent for thumbnail loading with memory + disk caching.
3. Test scrolling performance early with placeholder data (100+ items) on the oldest supported device.
4. Profile using Xcode Instruments (Metal System Trace) to identify GPU bottlenecks.
5. For the static framework, ensure the Kotlin/Native memory manager (new MM, which is default) is configured -- it handles garbage collection without freezing concerns.

### Priority: SHOULD FIX (design choices), track during development

---

## 11. Accessibility (VoiceOver)

### Current State
No accessibility annotations exist beyond the planned `contentDescription` values in the design system skill examples (e.g., on the password visibility toggle icon).

### iOS Behavior
CMP maps Compose semantics to iOS accessibility APIs:
- **`contentDescription`** maps to `accessibilityLabel`
- **`semantics { role = Role.Button }`** maps to `UIAccessibilityTraitButton`
- **`semantics { heading() }`** maps to `UIAccessibilityTraitHeader`
- **`mergeDescendants = true`** creates grouped accessibility elements
- **Focus ordering** follows Compose layout order

The mapping is functional but not as mature as native SwiftUI/UIKit accessibility:
- **VoiceOver rotor actions** (e.g., custom actions on list items) require explicit `semantics { customActions }` which maps through CMP.
- **Accessibility scroll** (three-finger swipe) works with `LazyColumn` but may feel less smooth than native.
- **Traits:** Not all `UIAccessibilityTrait` values have Compose `Role` equivalents.

### Issue
1. The planned `CircularProgressIndicator` in `PrimaryButton` during loading needs `contentDescription` for VoiceOver -- the skill example does not include it.
2. Image content (file thumbnails, icons) without `contentDescription` will be invisible to VoiceOver.
3. Custom gestures (long-press for context menu) need accessibility alternatives (VoiceOver custom actions).
4. The `ConfirmationDialog` component uses `AlertDialog` which should automatically expose its title and message to VoiceOver, but button role mapping should be verified.

### Recommendation
1. Add `contentDescription` to all `CircularProgressIndicator` instances: `Modifier.semantics { contentDescription = "Loading" }`.
2. Ensure every `Icon` and `Image` composable has a non-null `contentDescription` (or explicit `null` with a semantic merge for decorative images).
3. For the file browser list items, use `Modifier.semantics(mergeDescendants = true)` to group file name, size, and date into a single VoiceOver element.
4. Test VoiceOver navigation on every screen during development. Run Xcode's Accessibility Inspector.
5. For context menus triggered by long-press, add `semantics { customActions = listOf(...) }` so VoiceOver users can access those actions.

### Priority: SHOULD FIX
Accessibility is a legal requirement in many markets and a core quality indicator for iOS apps.

---

## Summary Table

| # | Area | Priority | iOS-Specific `actual` Needed? | Wave |
|---|------|----------|-------------------------------|------|
| 1 | Dark Mode Detection | SHOULD FIX | No (CMP handles it) | 0 |
| 2 | Safe Area / Notch | CRITICAL | No (CMP handles it, verify bottom sheet) | 0 |
| 3 | Text Rendering / Dynamic Type | SHOULD FIX | Yes (Dynamic Type reader) | 5 |
| 4 | Scroll Behavior | NICE TO HAVE | No (CMP provides iOS bounce) | 5 |
| 5 | Keyboard Handling | CRITICAL | No (use `imePadding()` in commonMain) | 0 |
| 6 | Navigation Gestures | SHOULD FIX | Yes (edge-swipe gesture) | 2-3 |
| 7 | Haptic Feedback | NICE TO HAVE | Yes (`UIImpactFeedbackGenerator`) | 5 |
| 8 | Status Bar | SHOULD FIX | Yes (Swift-side `preferredStatusBarStyle`) | 0 |
| 9a | Bottom Nav Height | NICE TO HAVE | No | 5 |
| 9b | Cursor / Selection Handles | NICE TO HAVE | No (Skia limitation) | -- |
| 9c | Button Press Feedback (Ripple) | SHOULD FIX | Yes (custom `Indication`) | 0 |
| 9d | Alert Dialogs | SHOULD FIX | Yes (native `UIAlertController` for critical) | 2 |
| 10 | Performance | SHOULD FIX | No (design choices in commonMain) | ongoing |
| 11 | Accessibility / VoiceOver | SHOULD FIX | No (semantics in commonMain) | ongoing |

---

## Immediate Actions (Before Wave 1)

These should be addressed when building the design system infrastructure:

1. **Keyboard handling in `FoldioScaffold`** -- use `WindowInsets.systemBars.union(WindowInsets.ime)` or add `imePadding()`. Add tap-to-dismiss-keyboard.
2. **Safe area verification** -- test on notched and Dynamic Island devices. Verify `ModalBottomSheet` home indicator handling.
3. **Status bar styling** -- update `iosApp` Swift code to manage `preferredStatusBarStyle` based on dark mode.
4. **Button ripple replacement** -- investigate CMP 1.10.x default `Indication` on iOS. If still ripple, create a platform-specific `AlphaIndication`.
5. **Dark mode wiring** -- ensure `FoldioTheme` calls `isSystemInDarkTheme()` and branches color schemes.

## iOS-Specific `actual` Declarations Needed

The following `expect`/`actual` declarations will be needed in `iosMain` for platform-specific behavior. These should be coordinated with `shared-dev`:

| Declaration | Purpose | Wave |
|---|---|---|
| `HapticFeedbackProvider` | `UIImpactFeedbackGenerator` bridge | 5 |
| `PlatformAlertDialog` | Native `UIAlertController` for critical dialogs | 2 |
| `DynamicTypeScaleProvider` | Read iOS Dynamic Type settings | 5 |
| `PlatformIndication` | iOS-style alpha press indication | 0 |
| `PlatformBackGesture` | Edge-swipe navigation gesture | 2-3 |
