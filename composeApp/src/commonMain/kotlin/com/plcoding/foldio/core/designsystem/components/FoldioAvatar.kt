package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Circular brand avatar rendered in the trailing slot of [FoldioBrandTopBar].
 *
 * Layout: solid circle filled with `colorScheme.primary` (brand blue
 * `#4F8EF7`) with a single uppercase letter centered in `onPrimary`. Matches
 * Figma `app-bar / brand` (925:203) — the avatar is the entry point to the
 * account surface (tap → `OpenAccount` action).
 *
 * PR #63 fix-loop-2b — retargeted from `extended.accent` (purple `#9B6FEB`)
 * to `colorScheme.primary` (blue `#4F8EF7`) per the designer drilldown of
 * `925:203`. The earlier purple binding was based on a misread of the Figma
 * spec; the captured color is the brand blue.
 *
 * Stateless per `feedback_no_remember_in_ds_components` — callers compute the
 * initial from a `displayName` or email and pass an explicit [onClick].
 *
 * @param initial single character; consumed via [String.firstOrNull] +
 *   [Char.uppercaseChar]. An empty or blank string falls back to '?'.
 * @param onClick optional tap handler. When null the avatar is non-interactive
 *   (no ripple, no role).
 * @param contentDescription accessibility label, e.g. "Account".
 * @param size diameter in dp (default 36dp matching the top-bar trailing slot).
 */
@Composable
fun FoldioAvatar(
    initial: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    size: Dp = 36.dp,
) {
    val resolved = initial.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val descriptionModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    val interactionModifier = if (onClick != null) {
        Modifier
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .then(interactionModifier)
            .then(descriptionModifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = resolved,
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
    }
}
