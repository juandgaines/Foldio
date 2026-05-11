package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Responsive container for auth-flow screens (FIX-LOOP-2 #1).
 *
 * Phone portrait renders content edge-to-edge with the standard horizontal
 * padding. On wider canvases — tablets in either orientation, phones in
 * landscape — the inner column is capped at [maxContentWidth] and centered
 * horizontally so headlines, fields, and buttons stay reading-width and don't
 * stretch awkwardly across the screen. The Figma file ships dedicated
 * `Email Verification — Tablet Portrait` (482:7) and `Email Verification —
 * Landscape` (474:7) frames; both use a centered narrow column on top of the
 * full-screen background, which is exactly what this composable produces.
 *
 * Vertical scrolling is handled internally so each auth screen no longer needs
 * its own `verticalScroll(rememberScrollState())` wrapper. Pass content via the
 * [ColumnScope] receiver — the column is laid out exactly like before, so screen
 * implementations port over with a one-line change.
 *
 * @param maxContentWidth maximum width of the inner column. Defaults to 480.dp,
 *   which matches Material 3's "compact width" upper bound and the Figma tablet
 *   portrait reference (~480-560dp content column on an 834dp-wide canvas).
 * @param horizontalPadding horizontal padding INSIDE the centered column —
 *   matches the screens' previous `padding(horizontal = spacing.lg)`.
 * @param verticalArrangement passed through to the inner [Column]. Defaults to
 *   [Arrangement.Top]; auth screens that center content vertically (e.g.
 *   [com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyScreen])
 *   override with [Arrangement.Center].
 */
@Composable
fun FoldioAuthLayout(
    modifier: Modifier = Modifier,
    maxContentWidth: Dp = 480.dp,
    horizontalPadding: Dp = FoldioTheme.spacing.lg,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val columnModifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .widthIn(max = maxContentWidth)
            .let { if (scrollable) it.verticalScroll(rememberScrollState()) else it }
            .padding(horizontal = horizontalPadding)
        Column(
            modifier = columnModifier,
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
