# Paging 3 — Remote-Only (Custom PagingSource, No Room)

Use this for ephemeral content where offline access has no value: search results, explore feeds, trending lists.

**Flow:** API → Custom PagingSource → Pager → ViewModel → Compose

> **Error handling:** Paging 3 has its own error model (`LoadState.Error`, `LoadResult.Error`).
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
// search/data/build.gradle.kts — NO Room plugin needed
plugins {
    id("com.<yourcompany>.convention.kmp.library")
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

// search/presentation/build.gradle.kts
plugins {
    id("com.<yourcompany>.convention.cmp.feature")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.paging.common)
            implementation(libs.paging.compose)
            implementation(projects.search.domain)
            implementation(projects.search.data)
        }
    }
}
```

For full module setup details, see **kmp-feature-module** skill.

## 2. API Service (Ktor)

```kotlin
// search/data/remote/SearchApi.kt
package com.<yourcompany>.search.data.remote

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import kotlinx.serialization.Serializable

@Serializable
data class SearchResultDto(
    val id: String,
    val title: String,
    val snippet: String
)

@Serializable
data class SearchResponse(
    val items: List<SearchResultDto>,
    val nextCursor: String?,
    val prevCursor: String?
)

interface SearchApi {
    suspend fun search(query: String, cursor: String?, limit: Int): SearchResponse
}

class KtorSearchApi(
    private val httpClient: HttpClient
) : SearchApi {
    override suspend fun search(query: String, cursor: String?, limit: Int): SearchResponse {
        return httpClient.get("/search") {
            parameter("q", query)
            parameter("cursor", cursor)
            parameter("limit", limit)
        }.body()
    }
}
```

For full Ktor client setup, see **kmp-api-service** skill.

## 3. Domain Model

```kotlin
// search/domain/SearchResult.kt
package com.<yourcompany>.search.domain

data class SearchResult(
    val id: String,
    val title: String,
    val snippet: String
)
```

## 4. Custom PagingSource

```kotlin
// search/data/SearchPagingSource.kt
package com.<yourcompany>.search.data

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.<yourcompany>.search.data.remote.SearchApi
import com.<yourcompany>.search.domain.SearchResult

/**
 * Network-only PagingSource — no Room, no RemoteMediator, no remote keys table.
 *
 * Key type is String (cursor), not Int (offset).
 * On error, LoadResult.Error propagates to LoadState.Error in the UI.
 *
 * A new instance is created per search query — PagingSource is single-use.
 * When the query changes, the old PagingSource is invalidated and a new one is created.
 */
class SearchPagingSource(
    private val api: SearchApi,
    private val query: String
) : PagingSource<String, SearchResult>() {

    override fun getRefreshKey(state: PagingState<String, SearchResult>): String? {
        // On refresh, start from the beginning
        return null
    }

    override suspend fun load(params: LoadParams<String>): LoadResult<String, SearchResult> {
        return try {
            val cursor = params.key  // null on first load
            val response = api.search(
                query = query,
                cursor = cursor,
                limit = params.loadSize
            )

            val results = response.items.map { dto ->
                SearchResult(
                    id = dto.id,
                    title = dto.title,
                    snippet = dto.snippet
                )
            }

            LoadResult.Page(
                data = results,
                prevKey = null,                // No backward paging for search
                nextKey = response.nextCursor   // null = end of pagination
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}
```

## 5. Repository

```kotlin
// search/domain/SearchRepository.kt
package com.<yourcompany>.search.domain

import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

interface SearchRepository {
    fun search(query: String): Flow<PagingData<SearchResult>>
}
```

```kotlin
// search/data/SearchRepositoryImpl.kt
package com.<yourcompany>.search.data

import androidx.paging.*
import com.<yourcompany>.search.data.remote.SearchApi
import com.<yourcompany>.search.domain.*
import kotlinx.coroutines.flow.Flow

class SearchRepositoryImpl(
    private val api: SearchApi
) : SearchRepository {

    override fun search(query: String): Flow<PagingData<SearchResult>> {
        return Pager(
            config = PagingConfig(
                pageSize = 20,
                prefetchDistance = 5,
                enablePlaceholders = false
            ),
            // No remoteMediator — API is the only data source
            pagingSourceFactory = {
                SearchPagingSource(api = api, query = query)
            }
        ).flow
    }
}
```

## 6. ViewModel (with Reactive Query Changes)

```kotlin
// search/presentation/SearchViewModel.kt
package com.<yourcompany>.search.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.<yourcompany>.search.domain.SearchRepository
import com.<yourcompany>.search.domain.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

class SearchViewModel(
    private val repository: SearchRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /**
     * When the query changes, flatMapLatest cancels the previous paging flow
     * and starts a new one. cachedIn survives config changes.
     *
     * debounce(300) avoids rapid-fire API calls while the user types.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pagingItems: Flow<PagingData<SearchResult>> = _query
        .debounce(300)
        .filter { it.isNotBlank() }
        .flatMapLatest { query ->
            repository.search(query)
        }
        .cachedIn(viewModelScope)

    fun onQueryChanged(newQuery: String) {
        _query.value = newQuery
    }
}
```

## 7. Koin Registration

```kotlin
// search/di/SearchModule.kt
package com.<yourcompany>.search.di

import com.<yourcompany>.search.data.*
import com.<yourcompany>.search.data.remote.*
import com.<yourcompany>.search.domain.*
import com.<yourcompany>.search.presentation.*
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val searchModule = module {
    singleOf(::KtorSearchApi) bind SearchApi::class
    singleOf(::SearchRepositoryImpl) bind SearchRepository::class
    viewModelOf(::SearchViewModel)
}
```
