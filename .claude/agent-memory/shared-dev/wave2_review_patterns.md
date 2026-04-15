---
name: Wave 2 review patterns — data layer
description: Recurring data-layer findings from the Wave 2 retrofit review (PRs #8–#15, 2026-04-15). Apply proactively when writing new repositories, API services, DAOs, RemoteMediators, paging sources, and DI modules.
type: feedback
---

When writing data-layer code in `core/` or any feature's `data/` / `domain/` /
`database/` packages, bake these in up-front rather than hitting them in
review. Full rationale in the main Claude-level memory entries
`feedback_data_layer_patterns` and `feedback_error_layer_boundaries`.

## Ktor + Room KMP are main-safe

Do NOT wrap suspend Ktor (`get/post/put/patch/delete`) or Room KMP DAO calls
in `withContext(dispatchers.io)`. Both libraries manage their own threading.
Wrapping is a context-switch for nothing, and doing it one layer up in a
repository that already wraps the service is a double-wrap.

`DispatcherProvider.io` is still warranted for genuine blocking work:
`File.readBytes()`, `BitmapFactory.decodeFile`, heavy synchronous crypto,
`System.loadLibrary`. Keep the injection pattern — just don't use it on
Ktor/Room sites.

## Always rethrow `CancellationException` from general catches

```kotlin
try {
    response.body<ErrorResponseDto>()
} catch (e: Exception) {
    if (e is CancellationException) throw e
    // handle real errors
}
```

Or narrow the catch: `catch (_: SerializationException)` /
`catch (_: IllegalArgumentException)` for deserialization boundaries. The
`ItemsApiService.parseConflictError` regression that originally caught all
`Exception` converted coroutine cancellations into bogus `DataError.Remote.CONFLICT`.

## Paging 3: wrap typed errors, don't stringify

```kotlin
// core/data/paging/DataErrorException.kt
class DataErrorException(val dataError: DataError) : Exception(dataError.toString())

// in RemoteMediator / PagingSource
is Result.Failure -> MediatorResult.Error(DataErrorException(apiResult.error))
```

UI can then pull the typed error back out with
`(loadState.error as? DataErrorException)?.dataError` for retry / banner
behaviour per error category.

## Room: index every filter / JOIN / sort column

```kotlin
@Entity(
    tableName = "items",
    indices = [Index("parentId"), Index("updatedAt")],
)
```

Always write the migration (`MIGRATION_N_N+1`) for any new index — SQLite
doesn't auto-create them. Register the migration in `CoreModule`'s
`FoldioDatabase` builder alongside the existing ones.

## Clear `remote_keys` when items move or delete

RemoteKeys rows are keyed by `itemId` but joined via the current `items.parentId`.
Any repository flow that deletes or reparents an item must also call
`remoteKeysDao.deleteById(itemId)` after API success; otherwise the old
parent's cursor history leaks into the new parent's paging (move) or orphans
accumulate (delete).

## Feature errors stay in feature, not core `DataError`

Core's `DataError` sealed interface has exactly three families: `Remote`,
`Local`, `Connection`. Any feature-specific conflict type
(DuplicateName / CircularMove / VersionConflict / ActiveUpload / anything
next-feature-adds) lives in the feature's domain:

```kotlin
// filemanagement/domain/FileManagementError.kt
sealed interface FileManagementError : DataError, Error {
    data object DuplicateName : FileManagementError
    data class VersionConflict(val currentVersionId: String) : FileManagementError
    // ...
}
```

The feature's presentation layer owns its own UiText mapping. Core's
`DataErrorToUiText` stays feature-agnostic (Remote / Local / Connection only
plus an `else -> error_unknown` catch-all). ViewModels dispatch with
`when (error) { is FileManagementError -> featureMap() else -> coreMap() }`.

## Chain `Result.map` / `onSuccess` instead of `when (result)` ladders

`core/domain/util/ResultExtensions.kt` has the helpers. Prefer:

```kotlin
return itemsApiService.createItem(request)
    .map { it.toDomain() }
    .onSuccess { item -> itemDao.upsert(item.toEntity()) }
```

Over:

```kotlin
return when (val apiResult = itemsApiService.createItem(request)) {
    is Result.Success -> { ... }
    is Result.Failure -> apiResult
}
```

`when` is still right when both branches have substantive, different
side-effect chains (e.g. cache-fallback on failure).

## Parsing conflict-detail ids: require non-blank

`VersionConflict(currentVersionId = details?...?.content ?: "")` silently
produces `VersionConflict("")`. Instead:

```kotlin
val id = details?.get("currentVersionId")?.jsonPrimitive?.content
    ?.takeIf { it.isNotBlank() }
id?.let { Result.Failure(FileManagementError.VersionConflict(it)) }
    ?: Result.Failure(DataError.Remote.CONFLICT)
```

## Naming

Prefer descriptive names over `Impl` suffix when the file communicates
*how* the implementation works — `RoomFileRepository`,
`DefaultUserRepository`, `KtorItemsApiService`. `...Impl` is a code-smell
when it's the only implementation and carries no information.
