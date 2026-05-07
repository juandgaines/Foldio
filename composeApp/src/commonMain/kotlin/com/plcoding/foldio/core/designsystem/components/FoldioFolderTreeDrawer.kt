package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 280x348 folder tree panel per Figma `folder-tree-drawer` (1114:1579).
 * Indented tree of folders with expand/collapse chevrons. Adaptive layout
 * (tablet/foldable) consumer; deferred wiring.
 */
data class FolderTreeNode(
    val id: String,
    val name: String,
    val depth: Int,
    val isExpanded: Boolean,
    val hasChildren: Boolean,
)

@Composable
fun FoldioFolderTreeDrawer(
    nodes: List<FolderTreeNode>,
    onFolderClick: (String) -> Unit,
    onToggleExpand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface)
            .width(280.dp),
    ) {
        items(items = nodes, key = { it.id }) { node ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clickable { onFolderClick(node.id) }
                    .padding(start = (16 + node.depth * 16).dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (node.hasChildren) {
                    Icon(
                        imageVector = if (node.isExpanded) {
                            Icons.Default.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                        },
                        contentDescription = if (node.isExpanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onToggleExpand(node.id) },
                    )
                } else {
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(20.dp))
                }
                HorizontalSpacer(width = 4.dp)
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                HorizontalSpacer(width = 8.dp)
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
