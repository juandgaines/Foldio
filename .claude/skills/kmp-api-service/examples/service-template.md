# KMP API Service Template

Complete code example for a feature API service. For networking infrastructure (safeCall, platformSafeCall, etc.), see `../networking-infrastructure.md`.

> **Project note (Foldio, 2026-05-11):** This template uses `/items` as a generic example noun. For Foldio code, R3 in `docs/implementation-plan/replan-2026-05-07.md` retires the legacy `/items` path and `FILE` enum — implement against `/files` and `REGULAR` instead. Treat the snippets below as structure only, not literal route strings.

## Part A: Domain Service Interface

**File:** `feature/items/domain/src/commonMain/kotlin/com/plcoding/items/domain/items/ItemService.kt`

```kotlin
package com.plcoding.items.domain.items

import com.plcoding.items.domain.models.Item
import com.plcoding.core.domain.util.DataError
import com.plcoding.core.domain.util.EmptyResult
import com.plcoding.core.domain.util.Result

interface ItemService {
    suspend fun getItems(): Result<List<Item>, DataError.Remote>
    suspend fun getItemById(id: String): Result<Item, DataError.Remote>
    suspend fun createItem(request: CreateItemRequest): Result<Item, DataError.Remote>
    suspend fun updateItem(id: String, request: UpdateItemRequest): EmptyResult<DataError.Remote>
    suspend fun deleteItem(id: String): EmptyResult<DataError.Remote>
}

// Domain models
data class Item(
    val id: String,
    val name: String,
    val description: String,
    val createdAt: Long
)

data class CreateItemRequest(
    val name: String,
    val description: String? = null
)

data class UpdateItemRequest(
    val name: String?,
    val description: String?
)
```

---

## Part B: DTOs and Mappers

### File: `feature/items/data/src/commonMain/kotlin/com/plcoding/items/data/dto/ItemDto.kt`

```kotlin
package com.plcoding.items.data.dto

import kotlinx.serialization.Serializable

@Serializable
data class ItemDto(
    val id: String,
    val name: String,
    val description: String,
    val createdAt: Long
)

@Serializable
data class CreateItemRequestDto(
    val name: String,
    val description: String? = null
)

@Serializable
data class UpdateItemRequestDto(
    val name: String? = null,
    val description: String? = null
)
```

### File: `feature/items/data/src/commonMain/kotlin/com/plcoding/items/data/mappers/ItemMappers.kt`

```kotlin
package com.plcoding.items.data.mappers

import com.plcoding.items.data.dto.ItemDto
import com.plcoding.items.data.dto.CreateItemRequestDto
import com.plcoding.items.data.dto.UpdateItemRequestDto
import com.plcoding.items.domain.items.Item
import com.plcoding.items.domain.items.CreateItemRequest
import com.plcoding.items.domain.items.UpdateItemRequest

fun ItemDto.toDomain(): Item {
    return Item(
        id = id,
        name = name,
        description = description,
        createdAt = createdAt
    )
}

fun Item.toDto(): ItemDto {
    return ItemDto(
        id = id,
        name = name,
        description = description,
        createdAt = createdAt
    )
}

fun CreateItemRequest.toDto(): CreateItemRequestDto {
    return CreateItemRequestDto(
        name = name,
        description = description
    )
}

fun UpdateItemRequest.toDto(): UpdateItemRequestDto {
    return UpdateItemRequestDto(
        name = name,
        description = description
    )
}
```

---

## Part C: Ktor Service Implementation

**File:** `feature/items/data/src/commonMain/kotlin/com/plcoding/items/data/items/KtorItemService.kt`

```kotlin
package com.plcoding.items.data.items

import com.plcoding.items.data.dto.ItemDto
import com.plcoding.items.data.dto.CreateItemRequestDto
import com.plcoding.items.data.dto.UpdateItemRequestDto
import com.plcoding.items.data.mappers.toDomain
import com.plcoding.items.data.mappers.toDto
import com.plcoding.items.domain.items.ItemService
import com.plcoding.items.domain.items.Item
import com.plcoding.items.domain.items.CreateItemRequest
import com.plcoding.items.domain.items.UpdateItemRequest
import com.plcoding.core.data.networking.delete
import com.plcoding.core.data.networking.get
import com.plcoding.core.data.networking.post
import com.plcoding.core.data.networking.put
import com.plcoding.core.domain.util.DataError
import com.plcoding.core.domain.util.EmptyResult
import com.plcoding.core.domain.util.Result
import com.plcoding.core.domain.util.asEmptyResult
import com.plcoding.core.domain.util.map
import io.ktor.client.HttpClient

class KtorItemService(
    private val httpClient: HttpClient
) : ItemService {

    override suspend fun getItems(): Result<List<Item>, DataError.Remote> {
        return httpClient.get<List<ItemDto>>(
            route = "/items"
        ).map { dtos ->
            dtos.map { it.toDomain() }
        }
    }

    override suspend fun getItemById(id: String): Result<Item, DataError.Remote> {
        return httpClient.get<ItemDto>(
            route = "/items/$id"
        ).map { it.toDomain() }
    }

    override suspend fun createItem(request: CreateItemRequest): Result<Item, DataError.Remote> {
        return httpClient.post<CreateItemRequestDto, ItemDto>(
            route = "/items",
            body = request.toDto()
        ).map { it.toDomain() }
    }

    override suspend fun updateItem(id: String, request: UpdateItemRequest): EmptyResult<DataError.Remote> {
        return httpClient.put<UpdateItemRequestDto, Unit>(
            route = "/items/$id",
            body = request.toDto()
        ).asEmptyResult()
    }

    override suspend fun deleteItem(id: String): EmptyResult<DataError.Remote> {
        return httpClient.delete<Unit>(
            route = "/items/$id"
        ).asEmptyResult()
    }
}
```

### Query Parameters Example

```kotlin
override suspend fun searchItems(
    query: String,
    limit: Int = 20,
    offset: Int = 0
): Result<List<Item>, DataError.Remote> {
    return httpClient.get<List<ItemDto>>(
        route = "/items/search",
        queryParams = mapOf(
            "q" to query,
            "limit" to limit.toString(),
            "offset" to offset.toString()
        )
    ).map { dtos ->
        dtos.map { it.toDomain() }
    }
}
```

---

## Part D: Koin Module Registration

**File:** `feature/items/data/src/commonMain/kotlin/com/plcoding/items/data/di/ItemDataModule.kt`

```kotlin
package com.plcoding.items.data.di

import com.plcoding.items.data.items.KtorItemService
import com.plcoding.items.domain.items.ItemService
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val itemDataModule = module {
    singleOf(::KtorItemService) bind ItemService::class
}
```

Wire into `composeApp/.../di/InitKoin.kt`:

```kotlin
fun initKoin(config: KoinAppDeclaration? = null) {
    startKoin {
        config?.invoke(this)
        modules(
            coreDataModule,
            itemDataModule,  // Add this line
            // ... other modules
        )
    }
}
```

---

## Part E: ViewModel Consumption

**File:** `feature/items/presentation/src/commonMain/kotlin/.../ItemListViewModel.kt`

```kotlin
class ItemListViewModel(
    private val itemService: ItemService
) : ViewModel() {

    private val _state = MutableStateFlow(ItemListState())
    val state: StateFlow<ItemListState> = _state.asStateFlow()

    init {
        loadItems()
    }

    fun onAction(action: ItemListAction) {
        when (action) {
            ItemListAction.OnLoadItems -> loadItems()
            is ItemListAction.OnDeleteItem -> deleteItem(action.itemId)
        }
    }

    private fun loadItems() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            itemService.getItems()
                .onSuccess { items ->
                    _state.update { it.copy(
                        items = items,
                        isLoading = false,
                        errorMessage = null
                    )}
                }
                .onFailure { error ->
                    _state.update { it.copy(
                        isLoading = false,
                        errorMessage = error.toUiText().asString()
                    )}
                }
        }
    }

    private fun deleteItem(itemId: String) {
        viewModelScope.launch {
            itemService.deleteItem(itemId)
                .onSuccess {
                    loadItems() // Refresh list
                }
                .onFailure { error ->
                    _state.update { it.copy(
                        errorMessage = error.toUiText().asString()
                    )}
                }
        }
    }
}
```
