package com.plcoding.foldio.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Figma semantic accent colors
val FoldioPrimary = Color(0xFF4F8EF7)
val FoldioSuccess = Color(0xFF23C55E)
val FoldioWarning = Color(0xFFF5A623)
val FoldioError = Color(0xFFF24D4D)
val FoldioAccent = Color(0xFF9B6FEB)
val FoldioOffline = Color(0xFF6B7280)

// Light theme surfaces & text (from Figma)
private val BackgroundLight = Color(0xFFF8F8FA)
private val SurfaceLight = Color(0xFFFFFFFF)
private val SurfaceVariantLight = Color(0xFFF0F0F5)
private val OnBackgroundLight = Color(0xFF0F0F11)
private val OnSurfaceLight = Color(0xFF0F0F11)
// WCAG AA fix: #5A5A68 on #F0F0F5 (surfaceVariant) = 5.34:1; previous #6B6B7A = 4.21:1 (fail). Light-only; dark uses OnSurfaceVariantDark.
private val OnSurfaceVariantLight = Color(0xFF5A5A68)
private val SecondaryLight = Color(0xFF6B6B7A)
private val OutlineLight = Color(0xFFE4E4EA)
private val OutlineVariantLight = Color(0xFFE4E4EA)

// Dark theme surfaces & text (from Figma)
private val BackgroundDark = Color(0xFF0F0F11)
private val SurfaceDark = Color(0xFF1A1A1F)
private val SurfaceVariantDark = Color(0xFF222228)
private val OnBackgroundDark = Color(0xFFF2F2F7)
private val OnSurfaceDark = Color(0xFFF2F2F7)
private val OnSurfaceVariantDark = Color(0xFF8E8E9A)
private val OutlineDark = Color(0xFF2A2A32)
private val OutlineVariantDark = Color(0xFF2A2A32)

// Derived container colors (tinted from Figma accents)
private val PrimaryContainerLight = Color(0xFFD7E5FD)
private val OnPrimaryContainerLight = Color(0xFF1A3866)
private val SecondaryContainerLight = Color(0xFFE4E4EA)
private val OnSecondaryContainerLight = Color(0xFF0F0F11)
private val TertiaryContainerLight = Color(0xFFEDE5FD)
private val OnTertiaryContainerLight = Color(0xFF3D1E7A)
private val ErrorContainerLight = Color(0xFFFDE8E8)
private val OnErrorContainerLight = Color(0xFF7A1A1A)

private val PrimaryContainerDark = Color(0xFF1A3866)
private val OnPrimaryContainerDark = Color(0xFFD7E5FD)
private val SecondaryContainerDark = Color(0xFF2A2A32)
private val OnSecondaryContainerDark = Color(0xFFF2F2F7)
private val TertiaryContainerDark = Color(0xFF3D1E7A)
private val OnTertiaryContainerDark = Color(0xFFEDE5FD)
private val ErrorContainerDark = Color(0xFF7A1A1A)
private val OnErrorContainerDark = Color(0xFFFDE8E8)

val FoldioLightColorScheme = lightColorScheme(
    primary = FoldioPrimary,
    // WCAG AA fix: #0F0F11 on #4F8EF7 (primary) = 6.45:1; Color.White on primary = 3.29:1 (fail). Light-only; dark FoldioDarkColorScheme.onPrimary still uses Color.White.
    onPrimary = Color(0xFF0F0F11),
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = FoldioAccent,
    onTertiary = Color.White,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    error = FoldioError,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight
)

val FoldioDarkColorScheme = darkColorScheme(
    primary = FoldioPrimary,
    onPrimary = Color.White,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = OnSurfaceVariantDark,
    onSecondary = BackgroundDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = FoldioAccent,
    onTertiary = BackgroundDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    error = FoldioError,
    onError = Color.White,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark
)

// Extended colors not covered by M3 ColorScheme.
// Dark variants are placeholder-identical until designer provides Figma dark adaptations.
// `surfaceElevated`, `outlineSubtle`, and the `fileKind*` tokens were added in DSM-004
// to back the redesigned Row variant of `FoldioStorageCard` (Figma 828:294) and the
// upcoming `FoldioStorageBreakdownCard` (Figma 2235:13979). They are dark-mode only this
// iteration; light values fall back to the dark hex per `feedback_dark_only_this_iteration`.
@Immutable
data class FoldioExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    val onWarning: Color,
    val offline: Color,
    val onOffline: Color,
    val surfaceElevated: Color,
    val outlineSubtle: Color,
    // PR #63 fix-loop-2 — brand accent (purple #9B6FEB) used by FoldioBrandTopBar
    // for folder glyph + wordmark and by FoldioAvatar for the circular background.
    // Distinct from `colorScheme.primary` (Figma brand blue) so the top bar can
    // carry the secondary accent tint per `app-bar / brand` (Figma 925:203).
    val accent: Color,
    val onAccent: Color,
    val fileKindImages: Color,
    val fileKindVideos: Color,
    val fileKindDocuments: Color,
    val fileKindAudio: Color,
    val fileKindArchives: Color,
    val fileKindOther: Color,
    val fileKindVersionHistory: Color,
    // AC-005 (file-versioning): pin glyph tint used on `FoldioVersionRow` and
    // related per-version surfaces. Distinct token (rather than reusing
    // `warning`) so the version-pin affordance can evolve independently of the
    // generic warning semantic. Bound to `FoldioWarning` (#F5A623) in both
    // light + dark variants for v1.
    val versionPin: Color,
)

// DSM-004 — Figma 828:294 (storage-card Row) + 2235:13979 (storage-breakdown-card)
// Dark elevated-surface + hairline tokens.
private val FoldioSurfaceElevatedDark = Color(0xFF151518)
private val FoldioOutlineSubtleDark = Color(0xFF2A2A30)
// Light variants: an elevated white card sits above the off-white page
// background (#F8F8FA) with a subtle #E4E4EA hairline — without these the
// storage + breakdown cards reused the near-black dark fill in light mode, so
// the dark `onSurface` text rendered dark-on-dark (illegible).
private val FoldioSurfaceElevatedLight = Color(0xFFFFFFFF)
private val FoldioOutlineSubtleLight = Color(0xFFE4E4EA)
private val FoldioFileKindImages = Color(0xFFFACC15)
private val FoldioFileKindVideos = Color(0xFFEC4899)
private val FoldioFileKindDocuments = Color(0xFF4F8EF7)
private val FoldioFileKindAudio = Color(0xFFF87171)
private val FoldioFileKindArchives = Color(0xFFF97316)
private val FoldioFileKindOther = Color(0xFF9CA3AF)
private val FoldioFileKindVersionHistory = Color(0xFF64748B)

val LightExtendedColors = FoldioExtendedColors(
    success = FoldioSuccess,
    onSuccess = Color.White,
    warning = FoldioWarning,
    onWarning = Color.White,
    offline = FoldioOffline,
    onOffline = Color.White,
    surfaceElevated = FoldioSurfaceElevatedLight,
    outlineSubtle = FoldioOutlineSubtleLight,
    accent = FoldioAccent,
    onAccent = Color.White,
    fileKindImages = FoldioFileKindImages,
    fileKindVideos = FoldioFileKindVideos,
    fileKindDocuments = FoldioFileKindDocuments,
    fileKindAudio = FoldioFileKindAudio,
    fileKindArchives = FoldioFileKindArchives,
    fileKindOther = FoldioFileKindOther,
    fileKindVersionHistory = FoldioFileKindVersionHistory,
    versionPin = FoldioWarning,
)

val DarkExtendedColors = FoldioExtendedColors(
    success = FoldioSuccess,
    onSuccess = Color.White,
    warning = FoldioWarning,
    onWarning = Color.White,
    offline = FoldioOffline,
    onOffline = Color.White,
    surfaceElevated = FoldioSurfaceElevatedDark,
    outlineSubtle = FoldioOutlineSubtleDark,
    accent = FoldioAccent,
    onAccent = Color.White,
    fileKindImages = FoldioFileKindImages,
    fileKindVideos = FoldioFileKindVideos,
    fileKindDocuments = FoldioFileKindDocuments,
    fileKindAudio = FoldioFileKindAudio,
    fileKindArchives = FoldioFileKindArchives,
    fileKindOther = FoldioFileKindOther,
    fileKindVersionHistory = FoldioFileKindVersionHistory,
    versionPin = FoldioWarning,
)

val LocalFoldioExtendedColors = staticCompositionLocalOf { LightExtendedColors }

val ColorScheme.extended: FoldioExtendedColors
    @ReadOnlyComposable
    @Composable
    get() = LocalFoldioExtendedColors.current
