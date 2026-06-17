package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import org.jetbrains.compose.resources.stringResource

/**
 * Layout density of [FoldioEmptyState] / [FoldioErrorState].
 *
 * - [SCREEN] (default): full-bleed centered layout. Used when the empty/error
 *   surface owns the entire screen (initial folder load, search no-results).
 * - [CARD]: compact 240×160 card with subdued illustration + tagline. Used
 *   when the empty/error state sits inside a section (Recents tab when no
 *   recents, Offline tab when up-to-date) per Figma `empty-state` (1130:2017).
 */
enum class EmptyStateDensity {
    SCREEN,
    CARD,
}

/**
 * Optional rounded "illustration plate" rendered behind the error icon in
 * [FoldioErrorState]. Used by full-screen error compositions that want the
 * Figma `Can't-load-X` plate styling (96dp circle in a muted error tone with
 * the error glyph centered).
 *
 * Per the W4.5 home design (`907:802` drilldown, `home.md` § A) the plate
 * for the Home full-error state is 96dp, fill `#3a1820`, icon tinted with
 * `colorScheme.error`. Other screens are free to define their own plate fill
 * via this slot rather than fork the DS component.
 *
 * @param backgroundColor plate fill — pass `#3a1820` for the home error
 *   plate, or any other tonal color for sibling error surfaces.
 * @param iconTint color applied to the inner icon.
 * @param size diameter in dp (default 96dp per Figma `907:802`).
 */
data class ErrorIconPlate(
    val backgroundColor: Color,
    val iconTint: Color,
    val size: androidx.compose.ui.unit.Dp = 96.dp,
)

@Composable
fun FoldioLoadingIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * @param iconPlate optional rounded plate rendered behind [icon]. Pass non-null
 *   to render the Figma `907:802`-style illustration plate (96dp circle in a
 *   muted error tone). Ignored when [icon] is null or when [density] is CARD.
 * @param primaryActionText override for the primary action label. When null
 *   the SCREEN density uses the default "Retry" string. Ignored under CARD
 *   density (which omits the CTA entirely).
 * @param secondaryAction optional slot rendered directly under the primary CTA
 *   inside the same centered column, so the two actions read as one group
 *   (Home full-error: "Try again" + "Go to Offline files"). Stateless — the
 *   caller supplies the composable (typically a `TextButton`). Ignored under
 *   CARD density (which omits the CTA entirely).
 */
@Composable
fun FoldioErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconPlate: ErrorIconPlate? = null,
    subtitle: String? = null,
    density: EmptyStateDensity = EmptyStateDensity.SCREEN,
    primaryActionText: String? = null,
    secondaryAction: (@Composable () -> Unit)? = null,
) {
    val containerModifier = when (density) {
        EmptyStateDensity.SCREEN -> modifier.fillMaxSize()
        EmptyStateDensity.CARD -> modifier.width(240.dp).height(160.dp)
    }
    Column(
        modifier = containerModifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val iconSize = if (density == EmptyStateDensity.CARD) 36.dp else 64.dp
        val horizontalPadding = if (density == EmptyStateDensity.CARD) 12.dp else 32.dp
        if (icon != null) {
            if (iconPlate != null && density == EmptyStateDensity.SCREEN) {
                // PR #63 fix-loop-2b — illustration plate per Figma `907:802`.
                // Renders the icon centered inside a rounded plate (default
                // 96dp) so the home full-error composition matches the
                // captured drilldown.
                Box(
                    modifier = Modifier
                        .size(iconPlate.size)
                        .clip(CircleShape)
                        .background(iconPlate.backgroundColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconPlate.iconTint,
                        modifier = Modifier.size(36.dp),
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(iconSize),
                )
            }
            VerticalSpacer(height = if (density == EmptyStateDensity.CARD) 8.dp else 16.dp)
        }
        Text(
            text = message,
            style = if (density == EmptyStateDensity.CARD) {
                MaterialTheme.typography.bodyMedium
            } else {
                MaterialTheme.typography.titleSmall
            },
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding)
        )
        if (subtitle != null) {
            VerticalSpacer(height = if (density == EmptyStateDensity.CARD) 4.dp else 8.dp)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = horizontalPadding),
            )
        }
        // CARD density omits the retry CTA — recovery happens at the surface
        // level (e.g. pull-to-refresh on the parent screen).
        if (density == EmptyStateDensity.SCREEN) {
            VerticalSpacer(height = 24.dp)
            FoldioPrimaryButton(
                text = primaryActionText ?: stringResource(Res.string.action_retry),
                onClick = onRetry,
                modifier = Modifier.width(160.dp)
            )
            // Secondary action sits directly under the primary CTA (8dp gap)
            // so both read as one centered group.
            if (secondaryAction != null) {
                VerticalSpacer(height = 8.dp)
                secondaryAction()
            }
        }
    }
}

/**
 * @param iconPlate optional rounded illustration plate rendered behind [icon],
 *   mirroring [FoldioErrorState]'s `iconPlate` slot. Pass non-null to render
 *   the Figma 72×72 tonal-circle plate used by Search Variants B/D (empty +
 *   no-results). Ignored under CARD density.
 */
@Composable
fun FoldioEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconPlate: ErrorIconPlate? = null,
    subtitle: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    density: EmptyStateDensity = EmptyStateDensity.SCREEN,
    // Optional override for the bare-icon tint (no plate). Defaults to the
    // neutral onSurfaceVariant; callers pass a semantic token (e.g. success
    // green for an "all synced" cloud-check). Ignored when [iconPlate] is set.
    iconTint: Color? = null,
) {
    val hasCta = actionText != null && onAction != null
    val containerModifier = when (density) {
        EmptyStateDensity.SCREEN -> modifier.fillMaxSize()
        // When the card carries a CTA the fixed 160dp height can't fit the
        // button — relax to a min-height so the card grows to wrap it.
        EmptyStateDensity.CARD -> if (hasCta) {
            modifier.width(240.dp).heightIn(min = 160.dp)
        } else {
            modifier.width(240.dp).height(160.dp)
        }
    }
    Column(
        modifier = containerModifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val iconSize = if (density == EmptyStateDensity.CARD) 36.dp else 64.dp
        val horizontalPadding = if (density == EmptyStateDensity.CARD) 12.dp else 32.dp
        if (icon != null) {
            if (iconPlate != null && density == EmptyStateDensity.SCREEN) {
                Box(
                    modifier = Modifier
                        .size(iconPlate.size)
                        .clip(CircleShape)
                        .background(iconPlate.backgroundColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconPlate.iconTint,
                        modifier = Modifier.size(36.dp),
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(iconSize),
                )
            }
            VerticalSpacer(height = if (density == EmptyStateDensity.CARD) 8.dp else 16.dp)
        }
        Text(
            text = message,
            style = if (density == EmptyStateDensity.CARD) {
                MaterialTheme.typography.bodyMedium
            } else {
                MaterialTheme.typography.titleSmall
            },
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding)
        )
        if (subtitle != null) {
            VerticalSpacer(height = if (density == EmptyStateDensity.CARD) 4.dp else 8.dp)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = horizontalPadding),
            )
        }
        // The action CTA renders under BOTH densities when an action is
        // supplied. CARD density still omits it by default (callers that pass
        // no `actionText` — e.g. the search no-results card — keep the
        // CTA-less layout); supplying `actionText`/`onAction` opts the card
        // into a compact CTA (Home "No files yet" → "Create a file").
        if (actionText != null && onAction != null) {
            VerticalSpacer(height = if (density == EmptyStateDensity.CARD) 12.dp else 24.dp)
            FoldioPrimaryButton(
                text = actionText,
                onClick = onAction,
            )
        }
    }
}
