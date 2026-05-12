package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioLoadingIndicator
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.presentation.util.RecentSection
import com.plcoding.foldio.filemanagement.presentation.util.categorizeByTime
import com.plcoding.foldio.filemanagement.presentation.util.formatRelativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentsScreen(
    state: RecentsState,
    onAction: (RecentsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    FoldioScaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "Recents",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        when {
            state.isLoading -> {
                FoldioLoadingIndicator(modifier = Modifier.padding(padding))
            }
            state.error != null -> {
                FoldioErrorState(
                    message = state.error.asString(),
                    onRetry = { onAction(RecentsAction.Refresh) },
                    modifier = Modifier.padding(padding),
                )
            }
            state.items.isEmpty() -> {
                FoldioEmptyState(
                    message = "No recent files yet",
                    icon = Icons.Default.Schedule,
                    modifier = Modifier.padding(padding),
                )
            }
            else -> {
                val grouped = groupBySection(state.items)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    grouped.forEach { (section, items) ->
                        stickyHeader(key = section.name) {
                            SectionHeader(section = section)
                        }
                        items(
                            items = items,
                            key = { it.id },
                        ) { item ->
                            FileItemRow(
                                icon = {
                                    FileTypeIcon(
                                        isFolder = item.type == FileType.FOLDER,
                                        extension = item.name.substringAfterLast('.', ""),
                                    )
                                },
                                name = item.name,
                                metadata = formatRelativeTime(item.updatedAt),
                                onClick = { onAction(RecentsAction.OnItemClick(item)) },
                                onOverflowClick = { },
                                onLongPress = { },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: RecentSection) {
    val label = when (section) {
        RecentSection.TODAY -> "TODAY"
        RecentSection.YESTERDAY -> "YESTERDAY"
        RecentSection.THIS_WEEK -> "THIS WEEK"
        RecentSection.EARLIER -> "EARLIER"
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

private fun groupBySection(items: List<Item>): List<Pair<RecentSection, List<Item>>> {
    val grouped = items.groupBy { categorizeByTime(it.updatedAt) }
    return RecentSection.entries
        .filter { grouped.containsKey(it) }
        .map { section -> section to (grouped[section] ?: emptyList()) }
}
