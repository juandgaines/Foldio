package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
/**
 * 390x56 brand top bar per Figma `app-bar / brand` (925:203).
 *
 * Layout: leading folder glyph (28×28) tinted `extended.accent` (purple
 * `#9B6FEB`) + "Foldio" wordmark in `onBackground` (near-white `#F2F2F7`) +
 * trailing avatar with `colorScheme.primary` (blue `#4F8EF7`) background.
 * The wordmark is NOT centered — the leading glyph + wordmark form a
 * left-anchored brand cluster, and the trailing slot pins the avatar to the
 * right edge.
 *
 * PR #63 fix-loop-5 — folder glyph + wordmark colors corrected per the
 * re-drilldown of Figma `925:203` (2026-05-13): folder is `#9B6FEB`
 * (extended.accent purple), wordmark is `#F2F2F7` (onBackground near-white),
 * avatar background stays `colorScheme.primary` (blue `#4F8EF7`). The
 * fix-loop-2b retarget to `colorScheme.primary` conflated the avatar's blue
 * with the folder/wordmark and was partially reverted here. The default
 * trailing slot renders [FoldioAvatar] with a "?" placeholder; callers pass
 * [avatarInitial] (e.g. derived from the user's email) and [onAvatarClick]
 * to wire account navigation. Callers can still override the full [trailing]
 * slot for non-avatar affordances.
 *
 * @param avatarInitial single character used by the default avatar. Ignored
 *   when [trailing] is overridden.
 * @param onAvatarClick tap handler for the default avatar. Ignored when
 *   [trailing] is overridden.
 * @param avatarContentDescription a11y label for the default avatar.
 */
@Composable
fun FoldioBrandTopBar(
    modifier: Modifier = Modifier,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    avatarInitial: String = "?",
    onAvatarClick: (() -> Unit)? = null,
    avatarContentDescription: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .height(56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            leading()
        } else {
            DefaultBrandLeading()
        }
        Text(
            text = "Foldio",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            trailing()
        } else {
            FoldioAvatar(
                initial = avatarInitial,
                onClick = onAvatarClick,
                contentDescription = avatarContentDescription,
            )
        }
    }
}

@Composable
private fun DefaultBrandLeading() {
    Icon(
        imageVector = Icons.Default.Folder,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.extended.accent,
        modifier = Modifier.size(28.dp),
    )
}
