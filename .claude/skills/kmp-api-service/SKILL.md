---
name: kmp-api-service
description: Create API service classes with Ktor HTTP client, DTOs, mappers, and Result-based error handling. Use when adding API calls, REST endpoints, network services, or HTTP requests in Android or KMP projects.
---

# KMP API Service Pattern

Creates API services following Ktor-based networking patterns with platform-specific error handling and `Result` type safety.

## Quick Start

Load only the file relevant to your current task:

| Task | File |
|---|---|
| Understand/modify networking infrastructure (safeCall, platformSafeCall, responseToResult) | `networking-infrastructure.md` |
| Understand Result type and DataError definitions | See **kmp-error-handling** skill |
| Create a new API service for a feature | `examples/service-template.md` |

## Architecture

```
Domain Layer (interface)  →  Data Layer (Ktor impl)  →  DTOs + Mappers
Returns Result<T, E>        Uses safeCall helpers         @Serializable classes
                            Platform-specific error
                            handling for iOS/JVM
```

## HTTP Extension Methods

| Method | Signature | Returns |
|---|---|---|
| `get<Response>()` | `(route, queryParams, builder)` | `Result<Response, DataError.Remote>` |
| `post<Request, Response>()` | `(route, body, queryParams, builder)` | `Result<Response, DataError.Remote>` |
| `put<Request, Response>()` | `(route, body, queryParams, builder)` | `Result<Response, DataError.Remote>` |
| `delete<Response>()` | `(route, queryParams, builder)` | `Result<Response, DataError.Remote>` |

## Pattern Flow

1. **Domain Interface** — Service contract with `Result<T, DataError.Remote>` return types
2. **DTOs** — `@Serializable` classes for request/response JSON mapping
3. **Mappers** — Extension functions: `Dto.toDomain()`, `Model.toDto()`
4. **Ktor Implementation** — Service class using httpClient extensions
5. **Koin Registration** — `singleOf(::KtorService) bind Service::class`
6. **ViewModel Consumption** — Chain `.onSuccess()` and `.onFailure()`

## Module Organization

```
core/
  domain/util/
    Result.kt                           # Custom Result<D, E> sealed interface
    DataError.kt                        # Domain error types (Remote, Local, Connection)
  data/networking/
    HttpClientExt.kt                    # commonMain: safeCall, responseToResult, constructRoute
    HttpClientExt.jvm.common.kt         # jvmCommonMain: platformSafeCall for Android+Desktop
    HttpClientExt.ios.kt                # iosMain: platformSafeCall for iOS
    HttpClientFactory.kt                # HttpClient configuration with plugins
    UrlConstants.kt                     # BASE_URL_HTTP, BASE_URL_WS

<feature>/
  domain/<name>/
    <Name>Service.kt                    # Interface returning Result<T, DataError.Remote>
  domain/models/
    <Model>.kt                          # Domain models
  data/<name>/
    Ktor<Name>Service.kt               # Ktor implementation
  data/dto/
    <Name>Dto.kt                        # @Serializable DTOs
  data/mappers/
    <Name>Mappers.kt                    # Dto.toDomain(), Model.toDto()
  data/di/
    <Name>DataModule.kt                 # Koin: singleOf(::Ktor<Name>Service) bind <Name>Service::class
```

## Related Skills

- **kmp-error-handling** — Result type patterns and DataError usage
- **kmp-platform-specific** — Expect/actual declaration organization
- **kmp-token-management** — JWT token refresh and auth header injection
- **kmp-dispatcher-provider** — Coroutine dispatcher management for networking
