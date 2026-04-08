# Paging 3 — Shared Compose UI, LoadState & Transformations

This file covers the **presentation layer** shared by both the cached (RemoteMediator) and remote-only (PagingSource) patterns. It always consumes `LazyPagingItems` and reacts to `LoadState`.

## 1. Screen Composable

```kotlin
// <name>/presentation/items_list/ItemsListScreen.kt
package com.<yourcompany>.<name>.presentation.items_list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ItemsListScreenRoot(
    viewModel: ItemsListViewModel = koinViewModel(),
    onItemClick: (String) -> Unit
) {
    val lazyPagingItems = viewModel.pagingItems.collectAsLazyPagingItems()

    ItemsListScreen(
        lazyPagingItems = lazyPagingItems,
        onItemClick = onItemClick
    )
}

@Composable
fun <T : Any> ItemsListScreen(
    lazyPagingItems: LazyPagingItems<T>,
    onItemClick: (String) -> Unit,
    itemKey: (T) -> String = { it.toString() },
    itemContent: @Composable (T) -> Unit = {}
) {
    Box(modifier = Modifier.fillMaxSize()) {

        // ── Initial Loading (empty + loading) ──
        if (lazyPagingItems.loadState.refresh is LoadState.Loading
            && lazyPagingItems.itemCount == 0
        ) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        // ── Initial Error (empty + error) ──
        if (lazyPagingItems.loadState.refresh is LoadState.Error
            && lazyPagingItems.itemCount == 0
        ) {
            val error = (lazyPagingItems.loadState.refresh as LoadState.Error).error
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = error.localizedMessage ?: "Failed to load",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { lazyPagingItems.retry() }) {
                    Text("Retry")
                }
            }
        }

        // ── Main List ──
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                count = lazyPagingItems.itemCount,
                key = { index -> lazyPagingItems[index]?.let(itemKey) ?: index }
            ) { index ->
                val item = lazyPagingItems[index]
                if (item != null) {
                    itemContent(item)
                }
            }

            // ── Append Loading (bottom spinner) ──
            if (lazyPagingItems.loadState.append is LoadState.Loading) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            }

            // ── Append Error (bottom retry) ──
            if (lazyPagingItems.loadState.append is LoadState.Error) {
                val error = (lazyPagingItems.loadState.append as LoadState.Error).error
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = error.localizedMessage ?: "Failed to load more",
                            color = MaterialTheme.colorScheme.error
                        )
                        Button(onClick = { lazyPagingItems.retry() }) {
                            Text("Retry")
                        }
                    }
                }
            }

            // ── End of list ──
            val appendState = lazyPagingItems.loadState.append
            if (appendState is LoadState.NotLoading
                && appendState.endOfPaginationReached
                && lazyPagingItems.itemCount > 0
            ) {
                item {
                    Text(
                        text = "No more items",
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}
```

## 2. Mediator vs Source LoadState (Cached Pattern Only)

When using RemoteMediator, the combined LoadState has both `.mediator` and `.source` components. This lets you show cached data while the remote refresh is still in progress:

```kotlin
@Composable
fun CachedListScreen(lazyPagingItems: LazyPagingItems<Item>) {
    // Show a subtle refresh indicator when the remote is refreshing
    // but local cache already has data
    val isRemoteRefreshing = lazyPagingItems.loadState.mediator?.refresh is LoadState.Loading
    val hasLocalData = lazyPagingItems.itemCount > 0

    if (isRemoteRefreshing && hasLocalData) {
        // Show inline refresh indicator (e.g., pull-to-refresh spinner)
        // while still displaying the cached list
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    // Remote error with local fallback — show cached data + error banner
    val remoteError = lazyPagingItems.loadState.mediator?.refresh as? LoadState.Error
    if (remoteError != null && hasLocalData) {
        // Show a snackbar/banner: "Couldn't refresh. Showing cached data."
        // The user still sees their offline data.
    }
}
```

## 3. Transforming PagingData

Apply transformations in the ViewModel or Repository, **before** `.cachedIn()`:

```kotlin
// Filter items
val filtered = repository.getPagedItems()
    .map { pagingData -> pagingData.filter { it.createdAt > cutoffTimestamp } }
    .cachedIn(viewModelScope)

// Map to UI model
val uiItems = repository.getPagedItems()
    .map { pagingData -> pagingData.map { item -> item.toUiModel() } }
    .cachedIn(viewModelScope)

// Insert separators (e.g., date headers between groups)
sealed interface ListItem {
    data class ItemRow(val item: Item) : ListItem
    data class DateHeader(val date: String) : ListItem
}

val withHeaders = repository.getPagedItems()
    .map { pagingData ->
        pagingData
            .map<Item, ListItem> { ListItem.ItemRow(it) }
            .insertSeparators { before, after ->
                if (before == null || after == null) return@insertSeparators null
                val beforeDate = (before as ListItem.ItemRow).item.dateGroup
                val afterDate = (after as ListItem.ItemRow).item.dateGroup
                if (beforeDate != afterDate) ListItem.DateHeader(afterDate) else null
            }
    }
    .cachedIn(viewModelScope)
```
