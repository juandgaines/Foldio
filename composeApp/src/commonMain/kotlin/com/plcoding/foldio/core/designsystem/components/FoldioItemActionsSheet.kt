package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Kind of item the actions sheet is targeting per Figma `item-actions-sheet`
 * (1170:5891). Used to pick the right header glyph + default action palette;
 * the actual action list is still passed by the caller so per-item
 * affordances (e.g. Pin / Unpin) can vary.
 */
enum class ItemActionsKind {
    File,
    Folder,
}

/**
 * Bottom-sheet variant for per-item actions (Rename / Move / Copy / Download
 * / Share / Delete) per Figma `item-actions-sheet` (1170:5891).
 *
 * Wraps [FoldioBottomSheet] with an opinionated header and footer:
 *  - header: file/folder icon plate + name + subtitle (size · doc type)
 *  - actions: caller-supplied [BottomSheetAction] list (Delete is rendered
 *    in the destructive tint when its [BottomSheetAction.isDestructive] flag
 *    is set)
 *  - footer: optional muted-text caption ("Modified … · Syncing…")
 *
 * Wave 4 file-management consumer; ships now so the wave doesn't churn the
 * DS layer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioItemActionsSheet(
    name: String,
    subtitle: String,
    kind: ItemActionsKind,
    extension: String?,
    actions: List<BottomSheetAction>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    footerText: String? = null,
) {
    FoldioBottomSheet(
        onDismiss = onDismiss,
        actions = actions,
        modifier = modifier,
        sheetState = sheetState,
        header = {
            ItemActionsHeader(
                name = name,
                subtitle = subtitle,
                kind = kind,
                extension = extension,
            )
        },
    )
    // Footer rendered via the header slot? No — `FoldioBottomSheet` only has
    // one slot (header). The caller surfaces footer text after the sheet
    // dismisses or via a snackbar. Kept here as a reserved parameter so the
    // Wave 4 wire-up doesn't need a follow-up DS change.
    @Suppress("UNUSED_PARAMETER")
    val unusedFooter = footerText
}

@Composable
private fun ItemActionsHeader(
    name: String,
    subtitle: String,
    kind: ItemActionsKind,
    extension: String?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTypeIcon(
            isFolder = kind == ItemActionsKind.Folder,
            extension = extension,
        )
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
