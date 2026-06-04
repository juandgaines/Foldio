package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Size axis for all four Foldio button kinds. Default = 48dp / 160dp min-width
 * (Figma button frame `817:198`). XS = 22dp / 64dp min-width — used for
 * compact secondary actions (chip-like dismiss/inline). S = 36dp / 64dp
 * min-width — used for tight CTA rows where the Default 15sp label wraps
 * (e.g. the 3-button D1 conflict-resolution row at 340dp dialog width;
 * Figma `1537:8727` renders the three CTAs single-line at ~36dp).
 *
 * Label typography stays Inter Semi Bold 15 (`labelLarge`) at Default + XS to
 * keep the chip-style affordance crisp; **S shrinks to `labelMedium`** (12sp
 * Medium) so three weight(1f) buttons can fit a 340dp parent without wrapping.
 */
enum class FoldioButtonSize {
    Default,
    S,
    XS,
}

private val FoldioButtonSize.minHeight
    get() = when (this) {
        FoldioButtonSize.Default -> 48.dp
        FoldioButtonSize.S -> 36.dp
        FoldioButtonSize.XS -> 22.dp
    }

private val FoldioButtonSize.minWidth
    get() = when (this) {
        FoldioButtonSize.Default -> 160.dp
        FoldioButtonSize.S -> 64.dp
        FoldioButtonSize.XS -> 64.dp
    }

/**
 * Per-size label style. Default + XS keep the canonical `labelLarge` (15sp
 * SemiBold). S drops to `labelMedium` (12sp Medium) so labels fit at narrow
 * widths — see Figma `1537:8727` D1 button row.
 */
private val FoldioButtonSize.labelStyle: TextStyle
    @Composable
    @ReadOnlyComposable
    get() = when (this) {
        FoldioButtonSize.Default,
        FoldioButtonSize.XS -> MaterialTheme.typography.labelLarge
        FoldioButtonSize.S -> MaterialTheme.typography.labelMedium
    }

@Composable
fun FoldioPrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    size: FoldioButtonSize = FoldioButtonSize.Default,
    modifier: Modifier = Modifier
) {
    // Figma disabled style: primary blue at 0.4 opacity with 60%-alpha `onPrimary` text,
    // NOT Material's default `onSurface @ 12%` grey. See delta cross-cutting #5.
    Button(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = size.minHeight)
            .widthIn(min = size.minWidth),
        enabled = enabled && !isLoading,
        shape = FoldioTheme.shapes.buttonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
        )
    ) {
        if (isLoading) {
            // PR comment 3350098581 — center the spinner in the button content area so it
            // does not drift left of center (Material's default ButtonContentPadding is
            // asymmetric relative to a 20dp spinner without an explicit Alignment).
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                )
            }
        } else {
            // softWrap = false: without it Compose word-wraps "Keep Mine" to a
            // second line and then maxLines=1 clips "Mine" off, leaving just
            // "Keep" visible. softWrap = false renders the whole label on one
            // line; overflow Visible accepts a few px of horizontal overflow
            // rather than clipping. Device-test screenshot regression on the
            // W5' conflict dialog (3-button row in a 340dp dialog).
            Text(
                text = text,
                style = size.labelStyle,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                // Without textAlign Center, a softWrap=false + overflow=Visible
                // Text renders from its TextAlign.Start (left edge) and any
                // horizontal overflow extends to the right — the label looks
                // off-center with extra padding on the left. Center keeps it
                // visually balanced even when the natural width exceeds the
                // weight(1f) slot.
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
fun FoldioSecondaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    size: FoldioButtonSize = FoldioButtonSize.Default,
    modifier: Modifier = Modifier
) {
    // Figma button frame `817:198`: 1.5dp border bound to `primary`, not `outline`.
    // Disabled: border + label drop to 0.4 opacity per Figma disabled rendering.
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = size.minHeight)
            .widthIn(min = size.minWidth),
        enabled = enabled && !isLoading,
        shape = FoldioTheme.shapes.buttonShape,
        border = BorderStroke(
            width = 1.5.dp,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            },
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
            disabledContentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
        )
    ) {
        if (isLoading) {
            // PR comment 3350098581 — center the spinner in the button content area so it
            // does not drift left of center (Material's default ButtonContentPadding is
            // asymmetric relative to a 20dp spinner without an explicit Alignment).
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp,
                )
            }
        } else {
            // softWrap = false: without it Compose word-wraps "Keep Mine" to a
            // second line and then maxLines=1 clips "Mine" off, leaving just
            // "Keep" visible. softWrap = false renders the whole label on one
            // line; overflow Visible accepts a few px of horizontal overflow
            // rather than clipping. Device-test screenshot regression on the
            // W5' conflict dialog (3-button row in a 340dp dialog).
            Text(
                text = text,
                style = size.labelStyle,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                // Without textAlign Center, a softWrap=false + overflow=Visible
                // Text renders from its TextAlign.Start (left edge) and any
                // horizontal overflow extends to the right — the label looks
                // off-center with extra padding on the left. Center keeps it
                // visually balanced even when the natural width exceeds the
                // weight(1f) slot.
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
fun FoldioDestructiveButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    size: FoldioButtonSize = FoldioButtonSize.Default,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = size.minHeight)
            .widthIn(min = size.minWidth),
        enabled = enabled && !isLoading,
        shape = FoldioTheme.shapes.buttonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
            disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
            disabledContentColor = MaterialTheme.colorScheme.onError.copy(alpha = 0.6f),
        )
    ) {
        if (isLoading) {
            // PR comment 3350098581 — center the spinner in the button content area so it
            // does not drift left of center (Material's default ButtonContentPadding is
            // asymmetric relative to a 20dp spinner without an explicit Alignment).
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onError,
                    strokeWidth = 2.dp,
                )
            }
        } else {
            Text(
                text,
                color = MaterialTheme.colorScheme.onError,
                style = size.labelStyle,
                maxLines = 1,
            )
        }
    }
}

/**
 * Ghost / text-only button. No background, no border. Loading state mirrors the
 * others — 20dp spinner replaces the label.
 *
 * [contentColor] defaults to `onSurface` (the canonical ghost label colour);
 * callers may override it for a destructive-intent ghost action (e.g. a "Clear
 * all" chip rendered in `colorScheme.error`). Stateless — the colour is hoisted,
 * not remembered.
 *
 * Figma button frame `817:198` Kind=Ghost.
 */
@Composable
fun FoldioGhostButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    size: FoldioButtonSize = FoldioButtonSize.Default,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = size.minHeight)
            .widthIn(min = size.minWidth),
        enabled = enabled && !isLoading,
        shape = FoldioTheme.shapes.buttonShape,
        colors = ButtonDefaults.textButtonColors(
            contentColor = contentColor,
            disabledContentColor = contentColor.copy(alpha = 0.4f),
        ),
    ) {
        if (isLoading) {
            // PR comment 3350098581 — center the spinner in the button content area so it
            // does not drift left of center (Material's default ButtonContentPadding is
            // asymmetric relative to a 20dp spinner without an explicit Alignment).
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
            }
        } else {
            // softWrap = false: without it Compose word-wraps "Keep Mine" to a
            // second line and then maxLines=1 clips "Mine" off, leaving just
            // "Keep" visible. softWrap = false renders the whole label on one
            // line; overflow Visible accepts a few px of horizontal overflow
            // rather than clipping. Device-test screenshot regression on the
            // W5' conflict dialog (3-button row in a 340dp dialog).
            Text(
                text = text,
                style = size.labelStyle,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                // Without textAlign Center, a softWrap=false + overflow=Visible
                // Text renders from its TextAlign.Start (left edge) and any
                // horizontal overflow extends to the right — the label looks
                // off-center with extra padding on the left. Center keeps it
                // visually balanced even when the natural width exceeds the
                // weight(1f) slot.
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
