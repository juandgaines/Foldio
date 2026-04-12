# Screenshot test patterns

Copy-pasteable patterns for common screenshot test scenarios in the Foldio project.

## Pattern 1: Screen with default state (light + dark)

The most common pattern. Covers the initial screen appearance a user sees on first load.

```kotlin
@PreviewTest
@Preview(name = "MyScreen - Light", showBackground = true)
@Composable
fun MyScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        MyScreen(
            state = MyScreenState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

@PreviewTest
@Preview(name = "MyScreen - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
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

## Pattern 2: Screen in error state

For screens that show inline errors, validation messages, or error banners.

```kotlin
@PreviewTest
@Preview(name = "Login - Error State", showBackground = true)
@Composable
fun LoginScreenErrorPreview() {
    FoldioTheme(darkTheme = false) {
        LoginScreen(
            state = LoginState(
                inlineError = UiText.DynamicString("Invalid credentials"),
                isLoading = false
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}
```

## Pattern 3: Screen in loading state

For screens with loading spinners or disabled buttons during async operations.

```kotlin
@PreviewTest
@Preview(name = "Login - Loading", showBackground = true)
@Composable
fun LoginScreenLoadingPreview() {
    FoldioTheme(darkTheme = false) {
        LoginScreen(
            state = LoginState(isLoading = true),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}
```

## Pattern 4: Isolated DS component

For design-system components that aren't full screens. Wrap in `FoldioTheme` + a `Surface` or `Box` for proper background.

```kotlin
@PreviewTest
@Preview(name = "PrimaryButton - Light", showBackground = true)
@Composable
fun PrimaryButtonLightPreview() {
    FoldioTheme(darkTheme = false) {
        FoldioPrimaryButton(
            text = "Sign In",
            isLoading = false,
            enabled = true,
            onClick = {}
        )
    }
}

@PreviewTest
@Preview(name = "PrimaryButton - Loading", showBackground = true)
@Composable
fun PrimaryButtonLoadingPreview() {
    FoldioTheme(darkTheme = false) {
        FoldioPrimaryButton(
            text = "Sign In",
            isLoading = true,
            enabled = true,
            onClick = {}
        )
    }
}
```

## Pattern 5: Screen with PagerState (Onboarding)

For screens that need a `PagerState`. Use `rememberPagerState` in the preview body.

```kotlin
@PreviewTest
@Preview(name = "Onboarding - Page 0", showBackground = true)
@Composable
fun OnboardingPage0Preview() {
    FoldioTheme(darkTheme = false) {
        OnboardingScreen(
            state = OnboardingState(),
            pagerState = rememberPagerState(pageCount = { 3 }),
            onAction = {}
        )
    }
}
```

## File organization

| File | Contents |
|---|---|
| `AuthScreenshots.kt` | 5 auth screens x 2 themes = 10 baseline previews |
| `AuthErrorScreenshots.kt` | Auth screens in error/loading/success states |
| `DesignSystemScreenshots.kt` | DS components: buttons, text fields, toggle, error banner |
| `HomeScreenshots.kt` | (future) FileBrowser, Recents, Settings screens |

## Naming convention

Preview function name: `{Screen}{State}{Theme}Preview`
- `LoginScreenLightPreview`
- `LoginScreenErrorLightPreview`
- `FoldioPrimaryButtonLoadingPreview`

Preview annotation name: `{Screen} - {State} - {Theme}`
- `@Preview(name = "Login - Light")`
- `@Preview(name = "Login - Error - Light")`

## Required imports

```kotlin
import android.content.res.Configuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
```
