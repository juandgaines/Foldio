---
name: kmp-token-management
description: Manage JWT tokens, refresh flows, and session lifecycle with Ktor Bearer Auth. Use when implementing authentication, token refresh, session storage, or logout in Android or KMP.
---

# KMP Token Management & Session Lifecycle

Patterns for secure token storage, refresh, and app-wide auth state in Kotlin Multiplatform (reference implementation).

## Token Storage Strategy

| Component | Storage | Format | Lifetime | Strategy |
|-----------|---------|--------|----------|----------|
| **Access Token** | DataStore (shared across platforms) | JWT | 15-60 min | Serialized in AuthInfo, auto-refresh on 401 |
| **Refresh Token** | DataStore (shared across platforms) | JWT | 30 days | Serialized in AuthInfo, rotated on refresh |
| **User Info** | DataStore (shared across platforms) | Serialized JSON | Session | Persisted with tokens in AuthInfo |

**Single-source-of-truth:** AuthInfo (accessToken, refreshToken, user) stored as JSON string in DataStore. No splitting between memory and disk — DataStore abstracts platform differences (SharedPreferences on Android, NSUserDefaults on iOS, etc.).

## Core Domain Models

```kotlin
// Domain (core:domain)
data class AuthInfo(
    val accessToken: String,
    val refreshToken: String,
    val user: User
)

data class User(
    val id: String,
    val email: String,
    val username: String,
    val hasVerifiedEmail: Boolean,
    val profilePictureUrl: String? = null
)

interface SessionStorage {
    fun observeAuthInfo(): Flow<AuthInfo?>
    suspend fun set(info: AuthInfo?)
}
```

## Key Design Rules

- ✓ AuthInfo serialized as JSON in DataStore (abstracts platform storage)
- ✓ Implement Ktor's built-in `Auth { bearer { } }` plugin
- ✓ `loadTokens` reads from SessionStorage.observeAuthInfo()
- ✓ `refreshTokens` handles 401 via POST /auth/refresh, updates AuthInfo
- ✓ Skip auth endpoints (containing "auth/") in refresh to prevent loops
- ✓ Clear AuthInfo (set null) on logout or refresh failure
- ✓ Use `Result<T, E>` pattern — never throw exceptions
- ✓ Serialize AuthInfo using kotlinx.serialization
- ✗ Do not store raw tokens outside SessionStorage
- ✗ Do not log tokens (even in debug builds)
- ✗ Do not send tokens in URL query params
- ✗ Do not make unauthenticated requests to auth endpoints during refresh

## Ktor Bearer Auth Plugin (Built-In)

The app uses Ktor's native Auth plugin. No custom plugin needed:

```kotlin
install(Auth) {
    bearer {
        loadTokens {
            sessionStorage.observeAuthInfo().firstOrNull()?.let {
                BearerTokens(accessToken = it.accessToken, refreshToken = it.refreshToken)
            }
        }
        refreshTokens {
            if(response.request.url.encodedPath.contains("auth/")) {
                return@refreshTokens null  // Skip to prevent loop
            }
            // POST to /auth/refresh, get AuthInfoSerializable back
            // Update sessionStorage via sessionStorage.set()
            // Return new BearerTokens or null
        }
    }
}
```

## Directory Structure

```
core/
  domain/
    auth/
      AuthInfo.kt              # Data class
      User.kt                  # Data class
      SessionStorage.kt        # Interface
  data/
    auth/
      DataStoreSessionStorage.kt   # SessionStorage implementation
    dto/
      AuthInfoSerializable.kt      # DTO for serialization
      UserSerializable.kt          # DTO for serialization
    mappers/
      AuthInfoMapper.kt            # toDomain/toSerializable extensions
    networking/
      HttpClientFactory.kt     # Ktor Auth plugin configuration
      HttpClientExt.kt         # HTTP helpers (get/post/put/delete)
  di/
    CoreDataModule.kt          # Koin registration
```

## Related Skills

- **kmp-encryption** — Required: tokens must be encrypted at rest via CryptoProvider before writing to DataStore (spec 015 mandates encrypted token storage)
- **kmp-api-service** — HTTP API calls using the HttpClient with auth
- **kmp-dispatcher-provider** — Coroutine context management

## See Also

- **examples/token-template.md** — Complete implementation guide with all code
- RFC 6750: Bearer Token Usage
- OAuth 2.0 Refresh Token Rotation
