package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioDialog(
    title: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
    isDestructive: Boolean = false,
    isConfirmLoading: Boolean = false,
    isConfirmEnabled: Boolean = true,
    content: @Composable (() -> Unit)? = null,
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
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (body != null) {
                    VerticalSpacer(height = 8.dp)
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (content != null) {
                    VerticalSpacer(height = 16.dp)
                    content()
                }

                VerticalSpacer(height = 24.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FoldioSecondaryButton(
                        text = cancelText,
                        onClick = onCancel,
                    )
                    HorizontalSpacer(width = 12.dp)
                    if (isDestructive) {
                        FoldioDestructiveButton(
                            text = confirmText,
                            onClick = onConfirm,
                            enabled = isConfirmEnabled && !isConfirmLoading,
                        )
                    } else {
                        FoldioPrimaryButton(
                            text = confirmText,
                            onClick = onConfirm,
                            enabled = isConfirmEnabled,
                            isLoading = isConfirmLoading,
                        )
                    }
                }
            }
        }
    }
}
