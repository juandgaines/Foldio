package com.plcoding.foldio.filemanagement.presentation.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.plcoding.foldio.core.designsystem.components.ErrorIconPlate
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioRecentSearchesList
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioScopeChips
import com.plcoding.foldio.core.designsystem.components.FoldioSearchListItem
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver.Companion.ROOT_LABEL
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.search_back_a11y
import foldio.composeapp.generated.resources.search_clear_a11y
import foldio.composeapp.generated.resources.search_error_body
import foldio.composeapp.generated.resources.search_error_retry
import foldio.composeapp.generated.resources.search_error_title
import foldio.composeapp.generated.resources.search_no_results
import foldio.composeapp.generated.resources.search_no_results_subtitle
import foldio.composeapp.generated.resources.search_offline_everywhere_banner
import foldio.composeapp.generated.resources.search_placeholder
import foldio.composeapp.generated.resources.search_start_typing
import foldio.composeapp.generated.resources.search_start_typing_subtitle
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
import com.plcoding.foldio.core.designsystem.components.SearchScope as DsSearchScope

/**
 * Preview helper — a [SearchScreen.resolveParentPath] resolver that always
 * returns [ROOT_LABEL]. Use in @Preview / golden wrappers that don't have a
 * Room-backed VM to query (WARN-002 follow-up).
 */
val previewParentPathResolver: suspend (String) -> String = { ROOT_LABEL }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchState,
    pagedResults: Flow<PagingData<Item>>,
    onAction: (SearchAction) -> Unit,
    resolveParentPath: suspend (String) -> String,
    modifier: Modifier = Modifier,
) {
    val items: LazyPagingItems<Item> = pagedResults.collectAsLazyPagingItems()

    FoldioScaffold(
        modifier = modifier,
        topBar = {
            // MAJOR-1: query field embedded inside the 56dp TopAppBar title
            // slot per Figma `app-bar / browse` search variant (1123:1636).
            // Previously the TopAppBar was empty and the SearchField rendered
            // as a separate Column row below it, doubling the top chrome to
            // ~112dp.
            TopAppBar(
                title = {
                    SearchField(
                        query = state.query,
                        onQueryChange = { onAction(SearchAction.OnQueryChange(it)) },
                        onClear = { onAction(SearchAction.ClearQuery) },
                        onSubmit = { onAction(SearchAction.SubmitQuery) },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { onAction(SearchAction.GoBack) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = stringResource(Res.string.search_back_a11y),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            VerticalSpacer(height = 8.dp)

            // AC-W6-015 / OFF-002 — offline banner sits above the scope-chips
            // band so the "Everywhere is unavailable" message stays adjacent
            // to the chip that's disabled.
            if (state.isOffline) {
                FoldioInlineCard(
                    text = stringResource(Res.string.search_offline_everywhere_banner),
                    kind = InlineCardKind.WARNING,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("search-offline-banner"),
                )
                VerticalSpacer(height = 8.dp)
            }

            // AC-W6-011..AC-W6-014 + AC-W6-030 — scope chip behaviour.
            // The DS component uses its own SearchScope enum (CURRENT /
            // EVERYWHERE); the feature-local scope (Current / Everywhere)
            // is mapped 1:1 here. We never let the user pick `Current` when
            // they're at root — the chip is hidden in that case.
            val showCurrentChip = state.currentFolderId != null
            val dsScope = when (state.scope) {
                SearchScope.Current -> DsSearchScope.CURRENT
                SearchScope.Everywhere -> DsSearchScope.EVERYWHERE
            }
            FoldioScopeChips(
                scope = dsScope,
                currentVisible = showCurrentChip,
                everywhereEnabled = !state.isOffline,
                // Replace the generic "Current" label with the launching
                // folder name (e.g. "Projects") so the user knows which
                // folder Current refers to. Falls back to the default
                // string when the name wasn't plumbed.
                currentLabel = state.currentFolderName,
                onScopeChange = { picked ->
                    val featureScope = when (picked) {
                        DsSearchScope.CURRENT -> SearchScope.Current
                        DsSearchScope.EVERYWHERE -> SearchScope.Everywhere
                    }
                    onAction(SearchAction.SetScope(featureScope))
                },
                modifier = Modifier.testTag("search-scope-chips"),
            )

            VerticalSpacer(height = 8.dp)

            SearchContent(
                query = state.query,
                items = items,
                recentSearches = state.recentSearches,
                resolveParentPath = resolveParentPath,
                onResultClick = { onAction(SearchAction.OnResultClick(it)) },
                onPickRecent = { onAction(SearchAction.PickRecent(it)) },
                onClearAllRecents = { onAction(SearchAction.ClearAllRecents) },
            )
        }
    }
}

@Composable
private fun SearchContent(
    query: String,
    items: LazyPagingItems<Item>,
    recentSearches: List<String>,
    resolveParentPath: suspend (String) -> String,
    onResultClick: (Item) -> Unit,
    onPickRecent: (String) -> Unit,
    onClearAllRecents: () -> Unit,
) {
    val refresh = items.loadState.refresh
    val isBlankQuery = query.isBlank()
    val isInitialLoading = refresh is LoadState.Loading && items.itemCount == 0
    val isError = refresh is LoadState.Error && items.itemCount == 0
    val isNoResults =
        refresh is LoadState.NotLoading && items.itemCount == 0 && query.isNotBlank()

    when {
        // Variant A — blank query AND prior history: render the recent
        // searches list (Figma `recent-searches` 1206:6756). Picking a row
        // dispatches PickRecent which populates the query field.
        isBlankQuery && recentSearches.isNotEmpty() -> FoldioRecentSearchesList(
            queries = recentSearches,
            onQueryClick = onPickRecent,
            onClearAll = onClearAllRecents,
            modifier = Modifier.testTag("search-recent-searches"),
        )
        // AC-W6-024 / AC-W6-027 — blank-query no-history empty state.
        isBlankQuery -> SearchEmptyNoInput()
        // Variant F — AC-W6-025: 5-row skeleton placeholder.
        isInitialLoading -> SearchSkeletonList()
        // Variant G — AC-W6-028 / AC-W6-029 / REL-002: network/server error.
        // Paging 3 `retry()` re-issues GET /search with the same query.
        isError -> SearchErrorState(onRetry = { items.retry() })
        // Variant D — AC-W6-026: no-results for a non-blank query.
        isNoResults -> SearchNoResultsState(query = query)
        // Variant C / E — populated results.
        else -> SearchResultsList(
            items = items,
            resolveParentPath = resolveParentPath,
            onResultClick = onResultClick,
        )
    }
}

/**
 * MAJOR-2 — 72×72 tonal-circle plate behind the leading icon per Figma
 * Search Variants B/D/G. Reused across SearchEmptyNoInput, SearchNoResultsState
 * and SearchErrorState so the three state bodies render with identical plate
 * styling.
 */
@Composable
private fun searchIconPlate(): ErrorIconPlate = ErrorIconPlate(
    backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
    size = 72.dp,
)

@Composable
fun SearchEmptyNoInput(modifier: Modifier = Modifier) {
    FoldioEmptyState(
        message = stringResource(Res.string.search_start_typing),
        subtitle = stringResource(Res.string.search_start_typing_subtitle),
        icon = Icons.Default.Search,
        iconPlate = searchIconPlate(),
        modifier = modifier.testTag("search-empty-no-input"),
    )
}

@Composable
fun SearchNoResultsState(query: String, modifier: Modifier = Modifier) {
    FoldioEmptyState(
        message = stringResource(Res.string.search_no_results, query),
        subtitle = stringResource(Res.string.search_no_results_subtitle),
        icon = Icons.Default.SearchOff,
        iconPlate = searchIconPlate(),
        modifier = modifier.testTag("search-empty-no-results"),
    )
}

@Composable
fun SearchErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    FoldioErrorState(
        message = stringResource(Res.string.search_error_title),
        subtitle = stringResource(Res.string.search_error_body),
        onRetry = onRetry,
        icon = Icons.Default.CloudOff,
        iconPlate = searchIconPlate(),
        primaryActionText = stringResource(Res.string.search_error_retry),
        modifier = modifier.testTag("search-error-state"),
    )
}

@Composable
private fun SearchResultsList(
    items: LazyPagingItems<Item>,
    resolveParentPath: suspend (String) -> String,
    onResultClick: (Item) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize().testTag("search-results-list")) {
        items(
            count = items.itemCount,
            key = items.itemKey { it.id },
        ) { index ->
            val item = items[index] ?: return@items
            SearchResultRow(
                item = item,
                resolveParentPath = resolveParentPath,
                onClick = { onResultClick(item) },
            )
        }
        // REL-001: Paging 3 keeps already-loaded pages visible if the next
        // page errors; the list does not go blank.
        if (items.loadState.append is LoadState.Loading) {
            item(key = "append_spinner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    item: Item,
    resolveParentPath: suspend (String) -> String,
    onClick: () -> Unit,
) {
    val parentPath by produceState(initialValue = ROOT_LABEL, item.id, resolveParentPath) {
        // AC-W6-016: parent-path resolver walks Room. While the suspend
        // resolves we keep "Root" as a sensible default so the row never
        // shows blank.
        value = resolveParentPath(item.id)
    }

    FoldioSearchListItem(
        icon = {
            FileTypeIcon(
                isFolder = item.type == FileType.FOLDER,
                extension = item.name.substringAfterLast('.', ""),
            )
        },
        name = item.name,
        parentPath = parentPath,
        onClick = onClick,
        onOverflowClick = onClick,
        modifier = Modifier.testTag("search-result-row-${item.id}"),
    )
}

@Composable
fun SearchSkeletonList(modifier: Modifier = Modifier) {
    // AC-W6-025 — 5 × 72dp skeleton rows with shimmer (foldioShimmer is
    // built into FoldioSkeletonRow). Width fractions vary so the
    // placeholder block reads naturally rather than as five identical rows.
    val widthFractions = listOf(
        0.60f to 0.35f,
        0.85f to 0.45f,
        0.45f to 0.30f,
        0.70f to 0.40f,
        0.55f to 0.32f,
    )
    Column(modifier = modifier.fillMaxSize().testTag("search-skeleton-list")) {
        widthFractions.forEach { (title, subtitle) ->
            FoldioSkeletonRow(
                titleWidthFraction = title,
                subtitleWidthFraction = subtitle,
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shapes = FoldioTheme.shapes
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor = if (isFocused) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }

    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.fieldShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, borderColor, shapes.fieldShape)
            .testTag("search-query-field"),
        singleLine = true,
        interactionSource = interactionSource,
        textStyle = MaterialTheme.typography.bodyLarge,
        // AND-001 / IOS-001 — keyboard shows a Search action. Pressing it
        // dispatches SubmitQuery so the entry is saved to recent searches.
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Search,
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
        ),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        placeholder = {
            Text(
                text = stringResource(Res.string.search_placeholder),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("search-clear-button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(Res.string.search_clear_a11y),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

