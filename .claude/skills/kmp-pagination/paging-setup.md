# Paging 3 Setup & Architecture Rationale

## Why Paging 3 Breaks Clean Architecture

Paging 3 types (`PagingData<T>`, `PagingSource`, `LazyPagingItems`, `LoadState`) **must leak across all layers** -- domain, data, and presentation. This is by design:

- `PagingSource` lives in the **data layer** (Room auto-generates it, or you write a custom one)
- `RemoteMediator` lives in the **data layer** (bridges API -> Room)
- `Pager` is created in the **data layer** but its `Flow<PagingData<T>>` is exposed through the repository interface
- `PagingData<T>` flows through **domain -> ViewModel -> UI**
- `LazyPagingItems` and `LoadState` are consumed in the **UI layer**

> **Our custom `Result<D, E>` is NOT used for paging flows.** Paging 3 has its own error model via `LoadState.Error` and `MediatorResult.Error`. Let Paging handle loading/error states; do not wrap `PagingData` in `Result`.
>
> See the **kmp-error-handling** skill for when `Result<D, E>` applies (non-paged API calls, writes, validation).

## KMP Dependencies

```toml
# gradle/libs.versions.toml
[versions]
paging = "3.3.6"   # Check latest stable at developer.android.com/jetpack/androidx/releases/paging

[libraries]
# commonMain -- core Paging types (PagingSource, Pager, PagingData, RemoteMediator)
paging-common = { module = "androidx.paging:paging-common", version.ref = "paging" }
# commonMain (Compose) -- collectAsLazyPagingItems(), LazyPagingItems
paging-compose = { module = "androidx.paging:paging-compose", version.ref = "paging" }
```

> **Note:** `paging-runtime` is Android-only. For KMP, use `paging-common` (all platforms) + `paging-compose` (Compose Multiplatform). The CashApp `multiplatform-paging` library is **deprecated** -- use official AndroidX artifacts.

## Module Setup

See **kmp-feature-module** skill for full convention plugin setup and module creation. Quick summary:

- **Data module** (`feature/<name>/data/build.gradle.kts`): Use `kmp.library` plugin. Add `room` plugin if implementing cached pattern.
- **Presentation module** (`feature/<name>/presentation/build.gradle.kts`): Use `cmp.feature` plugin (auto-includes Compose, Koin, Navigation).

For Room entity/DAO patterns, see **kmp-room-database** skill. For API service setup, see **kmp-api-service** skill.

## LoadState Quick Reference

```kotlin
val items = pagingData.collectAsLazyPagingItems()

items.loadState.refresh  // Initial load or pull-to-refresh
items.loadState.prepend  // Loading older items (top)
items.loadState.append   // Loading newer items (bottom) -- infinite scroll

// Each is one of:
LoadState.Loading                               // Currently fetching
LoadState.NotLoading(endOfPaginationReached)    // Idle
LoadState.Error(throwable)                       // Failed -- show retry

// With RemoteMediator, loadState also exposes .mediator vs .source:
items.loadState.mediator?.refresh  // Remote fetch state (RemoteMediator)
items.loadState.source.refresh     // Local cache state (Room PagingSource)
```
