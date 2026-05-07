package com.plcoding.foldio.core.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Thin alias kept for source-compatibility after DSM-003 generalised the
 * inline banner to [FoldioInlineCard]. New call sites should prefer
 * `FoldioInlineCard(kind = InlineCardKind.ERROR, ...)` directly. This wrapper
 * may be removed in a follow-up.
 */
@Composable
fun FoldioInlineErrorBanner(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoldioInlineCard(
        text = text,
        kind = InlineCardKind.ERROR,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}
