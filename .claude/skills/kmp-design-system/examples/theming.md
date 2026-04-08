# Theming and Colors

Chirp uses Material3 with extended custom colors for brand identity. All colors automatically adapt to light and dark themes.

## Material3 Color Access

Access standard Material3 colors in any `@Composable`:

```kotlin
@Composable
fun ThemedComponent() {
    // Primary colors (brand primary)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer

    // Secondary colors
    val secondary = MaterialTheme.colorScheme.secondary
    val onSecondary = MaterialTheme.colorScheme.onSecondary
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val onSecondaryContainer = MaterialTheme.colorScheme.onSecondaryContainer

    // Tertiary colors
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onTertiary = MaterialTheme.colorScheme.onTertiary
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val onTertiaryContainer = MaterialTheme.colorScheme.onTertiaryContainer

    // Semantic error colors
    val error = MaterialTheme.colorScheme.error
    val onError = MaterialTheme.colorScheme.onError
    val errorContainer = MaterialTheme.colorScheme.errorContainer
    val onErrorContainer = MaterialTheme.colorScheme.onErrorContainer

    // Surface colors
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceDim = MaterialTheme.colorScheme.surfaceDim
    val surfaceBright = MaterialTheme.colorScheme.surfaceBright

    // Outline and dividers
    val outline = MaterialTheme.colorScheme.outline
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant

    // Background
    val background = MaterialTheme.colorScheme.background
    val onBackground = MaterialTheme.colorScheme.onBackground

    // Scrim (overlay)
    val scrim = MaterialTheme.colorScheme.scrim

    // Example usage
    Text("Themed text", color = primary)
    Surface(color = secondaryContainer) {
        Text("Content", color = onSecondaryContainer)
    }
    Divider(color = outlineVariant)
}
```

## Extended Custom Colors

Beyond Material3, Chirp defines custom brand colors via an extension property. These are semantically grouped for messaging, UI accents, and brand identity.

### Define Extended Colors

```kotlin
// core/designsystem/src/commonMain/kotlin/com/plcoding/core/designsystem/theme/ExtendedColors.kt

package com.plcoding.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

data class ExtendedColors(
    // Brand accent
    val accentBrand: Color,
    val accentBrandDark: Color,

    // Semantic feedback
    val successLight: Color,
    val warningLight: Color,
    val infoLight: Color,

    // Chat message colors
    val bubbleReceived: Color,
    val bubbleSent: Color,

    // Cake/dessert theme (Chirp fun feature)
    val cakePrimary: Color,
    val cakeSecondary: Color
)

// Light theme variant
val lightExtendedColors = ExtendedColors(
    accentBrand = Color(0xFF6C5CE7),
    accentBrandDark = Color(0xFF5F3DC4),
    successLight = Color(0xFFEBF5E9),
    warningLight = Color(0xFFFFF3CD),
    infoLight = Color(0xFFD1ECF1),
    bubbleReceived = Color(0xFFE8E8E8),
    bubbleSent = Color(0xFFDFF5FF),
    cakePrimary = Color(0xFFFFA500),
    cakeSecondary = Color(0xFFFFD700)
)

// Dark theme variant
val darkExtendedColors = ExtendedColors(
    accentBrand = Color(0xFF8B7EEE),
    accentBrandDark = Color(0xFF6C5CE7),
    successLight = Color(0xFF2D5016),
    warningLight = Color(0xFF332701),
    infoLight = Color(0xFF002B36),
    bubbleReceived = Color(0xFF404040),
    bubbleSent = Color(0xFF1A3A4D),
    cakePrimary = Color(0xFFFF8C00),
    cakeSecondary = Color(0xFFFFA500)
)
```

### Extend ColorScheme

Make extended colors accessible via `MaterialTheme.colorScheme.extended`:

```kotlin
// core/designsystem/src/commonMain/kotlin/com/plcoding/core/designsystem/theme/Theme.kt

package com.plcoding.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

val ColorScheme.extended: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() {
        // Use surface luminance to detect dark theme
        return if (surface.luminance() > 0.5) {
            lightExtendedColors
        } else {
            darkExtendedColors
        }
    }
```

### Use Extended Colors in Composables

```kotlin
@Composable
fun BrandButton(
    text: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.extended.accentBrand
        )
    ) {
        Text(text)
    }
}

@Composable
fun ChatMessageBubble(
    message: String,
    isSent: Boolean
) {
    val bubbleColor = if (isSent) {
        MaterialTheme.colorScheme.extended.bubbleSent
    } else {
        MaterialTheme.colorScheme.extended.bubbleReceived
    }

    Surface(
        color = bubbleColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            message,
            modifier = Modifier.padding(8.dp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun SuccessMessage(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.extended.successLight,
        shape = RoundedCornerShape(4.dp)
    ) {
        Text(
            text,
            modifier = Modifier.padding(8.dp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
```

## Applying Theme at App Root

Apply Material3 theme with extended colors at the application root:

```kotlin
// composeApp/src/commonMain/kotlin/com/plcoding/app/App.kt

package com.plcoding.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

@Composable
fun App() {
    val isDarkTheme = isSystemInDarkTheme()

    val colorScheme = if (isDarkTheme) {
        darkColorScheme(
            primary = Color(0xFF6C5CE7),
            secondary = Color(0xFFFF6B6B),
            error = Color(0xFFB3261E),
            // ... other Material3 colors
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF6C5CE7),
            secondary = Color(0xFFFF6B6B),
            error = Color(0xFFB3261E),
            // ... other Material3 colors
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = appTypography(),
        shapes = appShapes()
    ) {
        NavigationRoot()
    }
}
```

All child composables automatically inherit colors and typography.

## Light vs. Dark Theme Behavior

Material3 colors automatically adapt based on `isSystemInDarkTheme()`:

```kotlin
@Composable
fun AdaptiveCard() {
    // These colors automatically change in dark mode
    val backgroundColor = MaterialTheme.colorScheme.surface
    val textColor = MaterialTheme.colorScheme.onSurface
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Text("This adapts to dark mode", color = textColor)
    }
}
```

No manual theme switching needed — Material3 handles all light/dark variants automatically.

## Semantic Color Usage

Use Material3 semantic colors instead of raw RGB values:

**Good:**
```kotlin
// Semantic - adapts to theme
Button(
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
    )
)
```

**Avoid:**
```kotlin
// Hard-coded - breaks in dark mode
Button(
    colors = ButtonDefaults.buttonColors(
        containerColor = Color(0xFF6C5CE7),
        contentColor = Color.White
    )
)
```

## Contrast and Accessibility

Material3 colors meet WCAG AA contrast standards out of the box:

- Primary text on surface: 4.5:1 contrast
- Secondary text on surface: 3:1 contrast
- Error messages: 4.5:1 contrast on errorContainer

All Material3 "on" colors are designed to ensure sufficient contrast with their container colors.

## Color Reference Guide

### Primary Colors
- `primary` — Main brand color, buttons, focus states
- `onPrimary` — Text/icons on primary backgrounds
- `primaryContainer` — Secondary brand surface (lower emphasis)
- `onPrimaryContainer` — Text on secondary surfaces

### Secondary Colors
- `secondary` — Secondary accents, secondary buttons
- `onSecondary` — Text on secondary containers
- `secondaryContainer` — Secondary container background

### Error State
- `error` — Error messages, destructive actions
- `onError` — Text on error backgrounds
- `errorContainer` — Subtle error backgrounds

### Surface and Text
- `surface` — Main screen background
- `onSurface` — Primary text color
- `surfaceVariant` — Secondary background (cards, containers)
- `onSurfaceVariant` — Secondary text color
- `outline` — Borders and dividers
- `outlineVariant` — Subtle borders

### Extended Custom Colors
- `accentBrand` — Chirp brand accent
- `bubbleSent` — User's sent messages
- `bubbleReceived` — Others' received messages
- `successLight` — Success state backgrounds
- `warningLight` — Warning state backgrounds

## Typography

Inherit Material3 typography in composables:

```kotlin
@Composable
fun StyledText() {
    Text("Headline", style = MaterialTheme.typography.headlineLarge)
    Text("Title", style = MaterialTheme.typography.titleMedium)
    Text("Body", style = MaterialTheme.typography.bodyMedium)
    Text("Label", style = MaterialTheme.typography.labelSmall)
}
```

All typography automatically adapts to theme settings and platform conventions.
