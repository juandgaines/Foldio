package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class BreadcrumbItem(
    val id: String?,
    val name: String,
)

@Composable
fun FoldioBreadcrumb(
    path: List<BreadcrumbItem>,
    onItemClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (path.size <= 1) return

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        path.forEachIndexed { index, item ->
            val isCurrent = index == path.lastIndex
            val color = if (isCurrent) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }

            Text(
                text = item.name,
                style = MaterialTheme.typography.bodySmall,
                color = color,
                modifier = if (!isCurrent) {
                    Modifier.clickable { onItemClick(item.id) }
                } else {
                    Modifier
                },
            )

            if (!isCurrent) {
                Text(
                    text = " > ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
