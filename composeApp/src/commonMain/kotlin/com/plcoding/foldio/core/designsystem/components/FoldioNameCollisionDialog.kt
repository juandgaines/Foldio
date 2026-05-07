package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_name_collision_dialog_body
import foldio.composeapp.generated.resources.ds_name_collision_dialog_cancel
import foldio.composeapp.generated.resources.ds_name_collision_dialog_keep_both
import foldio.composeapp.generated.resources.ds_name_collision_dialog_replace
import foldio.composeapp.generated.resources.ds_name_collision_dialog_title
import org.jetbrains.compose.resources.stringResource

/**
 * Name-collision dialog per Figma `name-collision-dialog` (1159:3134). Three
 * actions: Replace / Keep both / Cancel. Wave 4 upload/copy consumer.
 *
 * Built on [BasicAlertDialog] rather than [FoldioDialog] because the
 * three-button stacked layout doesn't map cleanly onto the two-button
 * confirm/cancel contract.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioNameCollisionDialog(
    existingName: String,
    onReplace: () -> Unit,
    onKeepBoth: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicAlertDialog(
        onDismissRequest = onCancel,
        modifier = modifier,
    ) {
        Surface(
            shape = FoldioTheme.shapes.dialogShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    text = stringResource(Res.string.ds_name_collision_dialog_title, existingName),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                VerticalSpacer(height = 8.dp)
                Text(
                    text = stringResource(Res.string.ds_name_collision_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VerticalSpacer(height = 24.dp)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FoldioPrimaryButton(
                        text = stringResource(Res.string.ds_name_collision_dialog_replace),
                        onClick = onReplace,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FoldioSecondaryButton(
                        text = stringResource(Res.string.ds_name_collision_dialog_keep_both),
                        onClick = onKeepBoth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FoldioGhostButton(
                        text = stringResource(Res.string.ds_name_collision_dialog_cancel),
                        onClick = onCancel,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
