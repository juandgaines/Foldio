package com.plcoding.foldio.core.designsystem.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Sheet exposing the per-version actions (Restore, Pin/Unpin, Compare,
 * Download, Delete) per Figma `version-actions-sheet` (1819:11261). Wave 5
 * deferred consumer.
 *
 * Built on [FoldioBottomSheet]; callers compose the actions list per their
 * domain (Restore vs Active distinction etc.).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioVersionActionsSheet(
    actions: List<BottomSheetAction>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    header: @Composable (() -> Unit)? = null,
) {
    FoldioBottomSheet(
        actions = actions,
        onDismiss = onDismiss,
        sheetState = sheetState,
        header = header,
        modifier = modifier,
    )
}
