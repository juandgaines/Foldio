# Paging 3 — Cached / Offline-First (RemoteMediator + Room)

Use this when users own the data and expect it offline: file lists, conversations, notifications, saved items.

**Flow:** API → RemoteMediator → Room → Room PagingSource → Pager → ViewModel → Compose

> **Error handling:** Paging 3 has its own error model (`LoadState.Error`, `MediatorResult.Error`).
> Our custom `Result<D, E>` from `core:domain` is **not used** for paging flows.
> See **kmp-error-handling** skill for non-paged operations.
>
> **Compose UI & LoadState handling:** See **examples/paging3-ui.md** (shared across both patterns).

## 1. Gradle Dependencies

```toml
# gradle/libs.versions.toml
[versions]
paging = "3.3.6"

[libraries]
paging-common = { module = "androidx.paging:paging-common", version.ref = "paging" }
paging-compose = { module = "androidx.paging:paging-compose", version.ref = "paging" }
```

```kotlin
// items/data/build.gradle.kts
plugins {
    id("com.<yourcompany>.convention.kmp.library")
    id("com.<yourcompany>.convention.room")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.paging.common)
            implementation(projects.core.data)
            implementation(projects.core.domain)
        }
    }
}

// items/presentation/build.gradle.kts
plugins {
    id("com.<yourcompany>.convention.cmp.feature")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.paging.common)
            implementation(libs.paging.compose)
            implementation(projects.items.domain)
            implementation(projects.items.data)
        }
    }
}
```

For full module setup details, see **kmp-feature-module** skill.

## 2. Domain Model

```kotlin
// items/domain/Item.kt
package com.<yourcompany>.items.domain

data class Item(
    val id: String,
    val title: String,
    val description: String,
    val createdAt: Long
)
```

## 3. Room Entities

```kotlin
// items/data/local/ItemEntity.kt
package com.<yourcompany>.items.data.local

import androidx.room.*

@Entity(tableName = "items")
data class ItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    @ColumnInfo("created_at") val createdAt: Long,
    @ColumnInfo("inserted_at") val insertedAt: Long = System.currentTimeMillis()
)
```

```kotlin
// items/data/local/RemoteKeysEntity.kt
package com.<yourcompany>.items.data.local

import androidx.room.*

/**
 * Stores the next/prev page cursors per item.
 * RemoteMediator reads these to determine which API page to fetch next.
 *
 * One row per item — on REFRESH, the whole table is cleared and rebuilt.
 */
@Entity(tableName = "items_remote_keys")
data class RemoteKeysEntity(
    @PrimaryKey val itemId: String,
    val prevCursor: String?,
    val nextCursor: String?
)
```

## 4. Room DAOs

```kotlin
// items/data/local/ItemsDao.kt
package com.<yourcompany>.items.data.local

import androidx.paging.PagingSource
import androidx.room.*

@Dao
interface ItemsDao {
    /**
     * Room auto-generates a PagingSource implementation from this query.
     * The Int key = row offset, managed internally by Paging/Room.
     * The UI never calls this directly — Pager does.
     */
    @Query("SELECT * FROM items ORDER BY created_at DESC")
    fun pagingSource(): PagingSource<Int, ItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ItemEntity>)

    @Query("DELETE FROM items")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM items")
    suspend fun count(): Int
}
```

```kotlin
// items/data/local/RemoteKeysDao.kt
package com.<yourcompany>.items.data.local

import androidx.room.*

@Dao
interface RemoteKeysDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(remoteKeys: List<RemoteKeysEntity>)

    @Query("SELECT * FROM items_remote_keys WHERE itemId = :itemId")
    suspend fun getRemoteKeyByItemId(itemId: String): RemoteKeysEntity?

    @Query("DELETE FROM items_remote_keys")
    suspend fun clearAll()

    @Query("SELECT nextCursor FROM items_remote_keys ORDER BY rowid DESC LIMIT 1")
    suspend fun getLastNextCursor(): String?
}
```

For full Room setup including database factory and migration patterns, see **kmp-room-database** skill.

## 5. API Service (Ktor)

```kotlin
// items/data/remote/ItemsApi.kt
package com.<yourcompany>.items.data.remote

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import kotlinx.serialization.Serializable

@Serializable
data class ItemDto(
    val id: String,
    val title: String,
    val description: String,
    val createdAt: Long
)

@Serializable
data class PaginatedResponse(
    val items: List<ItemDto>,
    val nextCursor: String?,
    val prevCursor: String?
)

interface ItemsApi {
    suspend fun getItems(cursor: String?, limit: Int): PaginatedResponse
}

class KtorItemsApi(
    private val httpClient: HttpClient
) : ItemsApi {
    override suspend fun getItems(cursor: String?, limit: Int): PaginatedResponse {
        return httpClient.get("/items") {
            parameter("cursor", cursor)
            parameter("limit", limit)
        }.body()
    }
}
```

For full Ktor client setup, see **kmp-api-service** skill.

## 6. RemoteMediator

```kotlin
// items/data/ItemsRemoteMediator.kt
package com.<yourcompany>.items.data

import androidx.paging.*
import androidx.room.withTransaction
import com.<yourcompany>.items.data.local.*
import com.<yourcompany>.items.data.remote.*

/**
 * Bridges the API and Room database for offline-first paging.
 *
 * Paging calls load() when:
 * - REFRESH: Initial load or pull-to-refresh → clear cache, fetch page 1
 * - APPEND: User scrolled to end → fetch next page using stored cursor
 * - PREPEND: User scrolled to top → typically no-op for chronological feeds
 *
 * Error handling: MediatorResult.Error(e) propagates to LoadState.Error
 * in the UI, which shows a retry button — no Result<D,E> needed.
 */
@OptIn(ExperimentalPagingApi::class)
class ItemsRemoteMediator(
    private val api: ItemsApi,
    private val database: AppDatabase,
    private val itemsDao: ItemsDao,
    private val remoteKeysDao: RemoteKeysDao
) : RemoteMediator<Int, ItemEntity>() {

    override suspend fun initialize(): InitializeAction {
        // LAUNCH_INITIAL_REFRESH = always hit the API on first load, even if cache exists.
        // Change to SKIP_INITIAL_REFRESH if you want to serve stale cache immediately
        // and refresh in the background (check cache age in that case).
        return InitializeAction.LAUNCH_INITIAL_REFRESH
    }

    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, ItemEntity>
    ): MediatorResult {
        return try {
            val cursor = when (loadType) {
                LoadType.REFRESH -> null

                LoadType.PREPEND -> {
                    return MediatorResult.Success(endOfPaginationReached = true)
                }

                LoadType.APPEND -> {
                    val lastCursor = remoteKeysDao.getLastNextCursor()
                    if (lastCursor == null) {
                        return MediatorResult.Success(endOfPaginationReached = true)
                    }
                    lastCursor
                }
            }

            val response = api.getItems(
                cursor = cursor,
                limit = state.config.pageSize
            )

            val endOfPaginationReached = response.nextCursor == null

            // Atomic transaction: clear (on refresh) + insert items + insert remote keys
            database.withTransaction {
                if (loadType == LoadType.REFRESH) {
                    itemsDao.clearAll()
                    remoteKeysDao.clearAll()
                }

                val entities = response.items.map { dto ->
                    ItemEntity(
                        id = dto.id,
                        title = dto.title,
                        description = dto.description,
                        createdAt = dto.createdAt
                    )
                }

                val keys = response.items.map { dto ->
                    RemoteKeysEntity(
                        itemId = dto.id,
                        prevCursor = response.prevCursor,
                        nextCursor = response.nextCursor
                    )
                }

                itemsDao.insertAll(entities)
                remoteKeysDao.insertAll(keys)
            }

            MediatorResult.Success(endOfPaginationReached = endOfPaginationReached)
        } catch (e: Exception) {
            MediatorResult.Error(e)
        }
    }
}
```

## 7. Repository

```kotlin
// items/domain/ItemsRepository.kt
package com.<yourcompany>.items.domain

import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/**
 * PagingData leaks into the domain interface — this is intentional.
 * Paging 3 types must span all layers.
 */
interface ItemsRepository {
    fun getPagedItems(): Flow<PagingData<Item>>
}
```

```kotlin
// items/data/ItemsRepositoryImpl.kt
package com.<yourcompany>.items.data

import androidx.paging.*
import com.<yourcompany>.items.data.local.*
import com.<yourcompany>.items.data.remote.*
import com.<yourcompany>.items.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ItemsRepositoryImpl(
    private val api: ItemsApi,
    private val database: AppDatabase,
    private val itemsDao: ItemsDao,
    private val remoteKeysDao: RemoteKeysDao
) : ItemsRepository {

    @OptIn(ExperimentalPagingApi::class)
    override fun getPagedItems(): Flow<PagingData<Item>> {
        return Pager(
            config = PagingConfig(
                pageSize = 20,
                prefetchDistance = 5,       // Start loading when 5 items from end
                initialLoadSize = 40,       // First load fetches 2x pageSize
                enablePlaceholders = false
            ),
            remoteMediator = ItemsRemoteMediator(
                api = api,
                database = database,
                itemsDao = itemsDao,
                remoteKeysDao = remoteKeysDao
            ),
            pagingSourceFactory = {
                // Room auto-generates PagingSource from the DAO query.
                // Room also invalidates and recreates it when data changes.
                itemsDao.pagingSource()
            }
        ).flow.map { pagingData ->
            pagingData.map { entity ->
                Item(
                    id = entity.id,
                    title = entity.title,
                    description = entity.description,
                    createdAt = entity.createdAt
                )
            }
        }
    }
}
```

## 8. ViewModel

```kotlin
// items/presentation/items_list/ItemsListViewModel.kt
package com.<yourcompany>.items.presentation.items_list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.<yourcompany>.items.domain.Item
import com.<yourcompany>.items.domain.ItemsRepository
import kotlinx.coroutines.flow.Flow

/**
 * ViewModel is thin — just caches the PagingData flow.
 *
 * .cachedIn(viewModelScope) ensures:
 * - PagingData survives configuration changes
 * - Previous pages aren't re-fetched on recomposition
 * - Paging lifecycle is tied to the ViewModel
 */
class ItemsListViewModel(
    repository: ItemsRepository
) : ViewModel() {

    val pagingItems: Flow<PagingData<Item>> = repository
        .getPagedItems()
        .cachedIn(viewModelScope)
}
```

## 9. Koin Registration

```kotlin
// items/di/ItemsPagingModule.kt
package com.<yourcompany>.items.di

import com.<yourcompany>.items.data.*
import com.<yourcompany>.items.data.local.*
import com.<yourcompany>.items.data.remote.*
import com.<yourcompany>.items.domain.*
import com.<yourcompany>.items.presentation.items_list.*
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val itemsPagingModule = module {
    singleOf(::KtorItemsApi) bind ItemsApi::class
    singleOf(::ItemsRepositoryImpl) bind ItemsRepository::class
    viewModelOf(::ItemsListViewModel)
}
```
