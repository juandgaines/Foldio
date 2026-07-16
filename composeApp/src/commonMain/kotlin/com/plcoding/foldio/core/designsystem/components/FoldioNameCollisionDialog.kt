package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_name_collision_dialog_body
import foldio.composeapp.generated.resources.ds_name_collision_dialog_keep_both
import foldio.composeapp.generated.resources.ds_name_collision_dialog_replace
import foldio.composeapp.generated.resources.ds_name_collision_dialog_skip
import foldio.composeapp.generated.resources.ds_name_collision_dialog_title
import foldio.composeapp.generated.resources.ds_name_collision_dialog_uploading_subtitle
import org.jetbrains.compose.resources.stringResource

/**
 * Name-collision dialog per Figma `name-collision-dialog` (1159:3134).
 *
 * Title + body + a file-preview row + three stacked actions (Replace primary
 * / Keep both ghost / Skip ghost). Wave 4 upload/copy consumer.
 *
 * The file-preview row is a 1-line "icon + name + subtitle" cell modelled on
 * `file-list-item-v2` but stripped down — it is informational, not
 * interactive. Pass `existingExtension = null` when previewing a folder
 * collision.
 *
 * Built on [BasicAlertDialog] rather than [FoldioDialog] because the
 * three-button stacked layout doesn't map onto the two-button confirm/cancel
 * contract.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioNameCollisionDialog(
    existingName: String,
    onReplace: () -> Unit,
    onKeepBoth: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    existingExtension: String? = null,
    sizeLabel: String? = null,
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
                    text = stringResource(Res.string.ds_name_collision_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = 8.dp)
                Text(
                    text = stringResource(Res.string.ds_name_collision_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                VerticalSpacer(height = 16.dp)

                FilePreviewRow(
                    name = existingName,
                    extension = existingExtension,
                    sizeLabel = sizeLabel,
                )

                VerticalSpacer(height = 20.dp)

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FoldioPrimaryButton(
                        text = stringResource(Res.string.ds_name_collision_dialog_replace),
                        onClick = onReplace,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FoldioGhostButton(
                        text = stringResource(Res.string.ds_name_collision_dialog_keep_both),
                        onClick = onKeepBoth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FoldioGhostButton(
                        text = stringResource(Res.string.ds_name_collision_dialog_skip),
                        onClick = onSkip,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilePreviewRow(
    name: String,
    extension: String?,
    sizeLabel: String?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FileTypeIcon(
            isFolder = extension == null,
            extension = extension,
        )
        Column(
            modifier = Modifier
                .weight(1f),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = sizeLabel?.let {
                stringResource(Res.string.ds_name_collision_dialog_uploading_subtitle, it)
            }
            if (subtitle != null) {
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
}
