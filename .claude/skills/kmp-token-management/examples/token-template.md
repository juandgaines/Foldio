# Token Management Template Code

Complete implementation based on Chirp's actual patterns: domain models, DataStore session storage, Ktor bearer auth, and ViewModel integration.

## Part A: Domain Models

Define the core auth models in `core:domain`:

```kotlin
// core/domain/src/commonMain/kotlin/com/plcoding/core/domain/auth/User.kt
package com.plcoding.core.domain.auth

data class User(
    val id: String,
    val email: String,
    val username: String,
    val hasVerifiedEmail: Boolean,
    val profilePictureUrl: String? = null
)
```

```kotlin
// core/domain/src/commonMain/kotlin/com/plcoding/core/domain/auth/AuthInfo.kt
package com.plcoding.core.domain.auth

data class AuthInfo(
    val accessToken: String,
    val refreshToken: String,
    val user: User
)
```

```kotlin
// core/domain/src/commonMain/kotlin/com/plcoding/core/domain/auth/SessionStorage.kt
package com.plcoding.core.domain.auth

import kotlinx.coroutines.flow.Flow

interface SessionStorage {
    /**
     * Reactive stream of AuthInfo.
     * Emits null when user is logged out.
     */
    fun observeAuthInfo(): Flow<AuthInfo?>

    /**
     * Save or clear auth state.
     * Pass null to logout (removes stored AuthInfo).
     */
    suspend fun set(info: AuthInfo?)
}
```

## Part B: Serializable DTOs & Mappers

Define serialization-friendly versions in `core:data`:

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/dto/UserSerializable.kt
package com.plcoding.core.data.dto

import kotlinx.serialization.Serializable

@Serializable
data class UserSerializable(
    val id: String,
    val email: String,
    val username: String,
    val hasVerifiedEmail: Boolean,
    val profilePictureUrl: String? = null
)
```

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/dto/AuthInfoSerializable.kt
package com.plcoding.core.data.dto

import kotlinx.serialization.Serializable

@Serializable
data class AuthInfoSerializable(
    val accessToken: String,
    val refreshToken: String,
    val user: UserSerializable
)
```

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/mappers/AuthInfoMapper.kt
package com.plcoding.core.data.mappers

import com.plcoding.core.data.dto.AuthInfoSerializable
import com.plcoding.core.data.dto.UserSerializable
import com.plcoding.core.domain.auth.AuthInfo
import com.plcoding.core.domain.auth.User

fun AuthInfoSerializable.toDomain(): AuthInfo {
    return AuthInfo(
        accessToken = accessToken,
        refreshToken = refreshToken,
        user = user.toDomain()
    )
}

fun UserSerializable.toDomain(): User {
    return User(
        id = id,
        email = email,
        username = username,
        hasVerifiedEmail = hasVerifiedEmail,
        profilePictureUrl = profilePictureUrl
    )
}

fun AuthInfo.toSerializable(): AuthInfoSerializable {
    return AuthInfoSerializable(
        accessToken = accessToken,
        refreshToken = refreshToken,
        user = user.toSerializable()
    )
}

fun User.toSerializable(): UserSerializable {
    return UserSerializable(
        id = id,
        email = email,
        username = username,
        hasVerifiedEmail = hasVerifiedEmail,
        profilePictureUrl = profilePictureUrl
    )
}
```

## Part C: DataStore-Based SessionStorage Implementation

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/auth/DataStoreSessionStorage.kt
package com.plcoding.core.data.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.plcoding.core.data.dto.AuthInfoSerializable
import com.plcoding.core.data.mappers.toDomain
import com.plcoding.core.data.mappers.toSerializable
import com.plcoding.core.domain.auth.AuthInfo
import com.plcoding.core.domain.auth.SessionStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class DataStoreSessionStorage(
    private val dataStore: DataStore<Preferences>
) : SessionStorage {

    private val authInfoKey = stringPreferencesKey("KEY_AUTH_INFO")

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override fun observeAuthInfo(): Flow<AuthInfo?> {
        return dataStore.data.map { preferences ->
            val serializedJson = preferences[authInfoKey]
            serializedJson?.let {
                json.decodeFromString<AuthInfoSerializable>(it).toDomain()
            }
        }
    }

    override suspend fun set(info: AuthInfo?) {
        if (info == null) {
            dataStore.edit {
                it.remove(authInfoKey)
            }
            return
        }

        val serialized = json.encodeToString(info.toSerializable())
        dataStore.edit { prefs ->
            prefs[authInfoKey] = serialized
        }
    }
}
```

Key features:
- **Reactive:** observeAuthInfo() returns a Flow that emits whenever DataStore changes
- **Simple API:** set(info) to save, set(null) to logout
- **JSON serialization:** Uses kotlinx.serialization for platform-agnostic persistence
- **Platform abstraction:** DataStore handles SharedPreferences on Android, NSUserDefaults on iOS, etc.

## Part D: Ktor HTTP Client with Bearer Auth

Reference the actual Chirp HttpClientFactory pattern:

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/dto/requests/RefreshRequest.kt
package com.plcoding.core.data.dto.requests

import kotlinx.serialization.Serializable

@Serializable
data class RefreshRequest(
    val refreshToken: String
)
```

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/networking/HttpClientFactory.kt
package com.plcoding.core.data.networking

import com.plcoding.core.data.BuildKonfig
import com.plcoding.core.data.dto.AuthInfoSerializable
import com.plcoding.core.data.dto.requests.RefreshRequest
import com.plcoding.core.data.mappers.toDomain
import com.plcoding.core.domain.auth.SessionStorage
import com.plcoding.core.domain.logging.ChirpLogger
import com.plcoding.core.domain.util.onFailure
import com.plcoding.core.domain.util.onSuccess
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.header
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.Json

class HttpClientFactory(
    private val chirpLogger: ChirpLogger,
    private val sessionStorage: SessionStorage,
) {

    fun create(engine: HttpClientEngine): HttpClient {
        return HttpClient(engine) {
            install(ContentNegotiation) {
                json(
                    json = Json {
                        ignoreUnknownKeys = true
                    }
                )
            }
            install(HttpTimeout) {
                socketTimeoutMillis = 20_000L
                requestTimeoutMillis = 20_000L
            }
            install(Logging) {
                logger = object : Logger {
                    override fun log(message: String) {
                        chirpLogger.debug(message)
                    }
                }
                level = LogLevel.ALL
            }
            install(WebSockets) {
                pingIntervalMillis = 20_000L
            }
            defaultRequest {
                header("x-api-key", BuildKonfig.API_KEY)
                contentType(ContentType.Application.Json)
            }

            // Bearer auth with automatic token refresh
            install(Auth) {
                bearer {
                    // Load current tokens from SessionStorage
                    loadTokens {
                        sessionStorage
                            .observeAuthInfo()
                            .firstOrNull()
                            ?.let {
                                BearerTokens(
                                    accessToken = it.accessToken,
                                    refreshToken = it.refreshToken
                                )
                            }
                    }

                    // Refresh tokens on 401 response
                    refreshTokens {
                        // Skip auth endpoints to prevent infinite loops
                        if (response.request.url.encodedPath.contains("auth/")) {
                            return@refreshTokens null
                        }

                        // Get current refresh token
                        val authInfo = sessionStorage.observeAuthInfo().firstOrNull()
                        if (authInfo?.refreshToken.isNullOrBlank()) {
                            sessionStorage.set(null)  // Clear on missing refresh token
                            return@refreshTokens null
                        }

                        var bearerTokens: BearerTokens? = null

                        // POST /auth/refresh with refresh token
                        client.post<RefreshRequest, AuthInfoSerializable>(
                            route = "/auth/refresh",
                            body = RefreshRequest(
                                refreshToken = authInfo.refreshToken
                            ),
                            builder = {
                                markAsRefreshTokenRequest()
                            }
                        ).onSuccess { newAuthInfo ->
                            // Update SessionStorage with new tokens
                            sessionStorage.set(newAuthInfo.toDomain())
                            bearerTokens = BearerTokens(
                                accessToken = newAuthInfo.accessToken,
                                refreshToken = newAuthInfo.refreshToken
                            )
                        }.onFailure { error ->
                            // Clear auth on refresh failure
                            sessionStorage.set(null)
                        }

                        bearerTokens
                    }
                }
            }
        }
    }
}
```

Key patterns:
- **loadTokens:** Called before each request to add Bearer header
- **refreshTokens:** Called on 401, attempts to refresh via /auth/refresh
- **Skip auth endpoints:** Check encodedPath to avoid loops
- **Result pattern:** Uses `.onSuccess()` and `.onFailure()` for error handling
- **Atomic updates:** SessionStorage.set() updates AuthInfo atomically

## Part E: HTTP Helpers

Chirp provides convenient HTTP extension functions that work with the Result type:

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/networking/HttpClientExt.kt
package com.plcoding.core.data.networking

import com.plcoding.core.domain.util.DataError
import com.plcoding.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse

expect suspend fun <T> platformSafeCall(
    execute: suspend () -> HttpResponse,
    handleResponse: suspend (HttpResponse) -> Result<T, DataError.Remote>
): Result<T, DataError.Remote>

suspend inline fun <reified Request, reified Response : Any> HttpClient.post(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = mapOf(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {}
): Result<Response, DataError.Remote> {
    return safeCall {
        post {
            url(constructRoute(route))
            queryParams.forEach { (key, value) ->
                parameter(key, value)
            }
            setBody(body)
            builder()
        }
    }
}

suspend inline fun <reified Response : Any> HttpClient.get(
    route: String,
    queryParams: Map<String, Any> = mapOf(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {}
): Result<Response, DataError.Remote> {
    return safeCall {
        get {
            url(constructRoute(route))
            queryParams.forEach { (key, value) ->
                parameter(key, value)
            }
            builder()
        }
    }
}

suspend inline fun <reified Response : Any> HttpClient.delete(
    route: String,
    queryParams: Map<String, Any> = mapOf(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {}
): Result<Response, DataError.Remote> {
    return safeCall {
        delete {
            url(constructRoute(route))
            queryParams.forEach { (key, value) ->
                parameter(key, value)
            }
            builder()
        }
    }
}

suspend inline fun <reified Request, reified Response : Any> HttpClient.put(
    route: String,
    queryParams: Map<String, Any> = mapOf(),
    body: Request,
    crossinline builder: HttpRequestBuilder.() -> Unit = {}
): Result<Response, DataError.Remote> {
    return safeCall {
        put {
            url(constructRoute(route))
            queryParams.forEach { (key, value) ->
                parameter(key, value)
            }
            setBody(body)
            builder()
        }
    }
}

suspend inline fun <reified T> safeCall(
    noinline execute: suspend () -> HttpResponse
): Result<T, DataError.Remote> {
    return platformSafeCall(execute = execute) { response ->
        responseToResult(response)
    }
}

suspend inline fun <reified T> responseToResult(response: HttpResponse): Result<T, DataError.Remote> {
    return when (response.status.value) {
        in 200..299 -> {
            try {
                Result.Success(response.body<T>())
            } catch (e: NoTransformationFoundException) {
                Result.Failure(DataError.Remote.SERIALIZATION)
            }
        }
        400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
        401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
        403 -> Result.Failure(DataError.Remote.FORBIDDEN)
        404 -> Result.Failure(DataError.Remote.NOT_FOUND)
        408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
        409 -> Result.Failure(DataError.Remote.CONFLICT)
        413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
        429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
        500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
        503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
        else -> Result.Failure(DataError.Remote.UNKNOWN)
    }
}

fun constructRoute(route: String): String {
    return when {
        route.contains(UrlConstants.BASE_URL_HTTP) -> route
        route.startsWith("/") -> "${UrlConstants.BASE_URL_HTTP}$route"
        else -> "${UrlConstants.BASE_URL_HTTP}/$route"
    }
}
```

Usage example:
```kotlin
httpClient.post<LoginRequest, AuthInfoSerializable>(
    route = "/auth/login",
    body = LoginRequest(email, password)
).onSuccess { authInfo ->
    sessionStorage.set(authInfo.toDomain())
}.onFailure { error ->
    // Handle DataError.Remote
}
```

## Part F: Koin Registration

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/di/CoreDataModule.kt
package com.plcoding.core.data.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.plcoding.core.data.auth.DataStoreSessionStorage
import com.plcoding.core.data.networking.HttpClientFactory
import com.plcoding.core.domain.auth.SessionStorage
import com.plcoding.core.domain.logging.ChirpLogger
import io.ktor.client.HttpClient
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val coreDataModule = module {
    // SessionStorage backed by DataStore
    single<SessionStorage> {
        DataStoreSessionStorage(dataStore = get<DataStore<Preferences>>())
    }

    // HttpClient factory
    singleOf(::HttpClientFactory)

    // HttpClient (created by factory)
    single<HttpClient> {
        val factory = get<HttpClientFactory>()
        val engine = platformHttpClientEngine()  // Platform-specific engine
        factory.create(engine)
    }
}
```

Include in `composeApp/src/commonMain/kotlin/.../di/InitKoin.kt`:
```kotlin
val allModules = listOf(
    coreDataModule,
    // ... other modules
)
```

## Part G: ViewModel Integration

```kotlin
// feature/auth/presentation/src/commonMain/kotlin/com/plcoding/feature/auth/presentation/login/LoginScreenViewModel.kt
package com.plcoding.feature.auth.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.core.domain.auth.SessionStorage
import com.plcoding.core.domain.util.Result
import io.ktor.client.HttpClient
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface LoginAction {
    data class LoginWithEmail(val email: String, val password: String) : LoginAction
    object Logout : LoginAction
}

sealed interface LoginEvent {
    object LoginSuccess : LoginEvent
    data class LoginError(val message: String) : LoginEvent
    object LogoutSuccess : LoginEvent
}

data class LoginState(
    val isLoading: Boolean = false,
    val error: String? = null
)

class LoginScreenViewModel(
    private val sessionStorage: SessionStorage,
    private val httpClient: HttpClient,
    private val authService: AuthService
) : ViewModel() {

    private val _state = MutableStateFlow(LoginState())
    val state = _state.asStateFlow()

    private val _events = Channel<LoginEvent>()
    val events = _events.receiveAsFlow()

    fun onAction(action: LoginAction) {
        when (action) {
            is LoginAction.LoginWithEmail -> loginWithEmail(action.email, action.password)
            is LoginAction.Logout -> logout()
        }
    }

    private fun loginWithEmail(email: String, password: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null)

            authService.login(email, password)
                .onSuccess { authInfo ->
                    sessionStorage.set(authInfo)
                    _events.send(LoginEvent.LoginSuccess)
                    _state.value = _state.value.copy(isLoading = false)
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = "Login failed: ${error.name}"
                    )
                }
        }
    }

    private fun logout() {
        viewModelScope.launch {
            sessionStorage.set(null)
            _events.send(LoginEvent.LogoutSuccess)
        }
    }
}

interface AuthService {
    suspend fun login(email: String, password: String): Result<AuthInfo, DataError.Remote>
}
```

Observe auth state in a root composable:
```kotlin
@Composable
fun AppRoot(viewModel: AuthViewModel) {
    val authInfo by viewModel.sessionStorage.observeAuthInfo()
        .collectAsStateWithLifecycle(initialValue = null)

    when {
        authInfo != null -> MainScreen()
        else -> LoginScreen()
    }
}
```

## Key Takeaways

1. **Single DataStore** — AuthInfo stored as JSON, simple reactive API
2. **Ktor's Auth plugin** — Built-in bearer auth, no custom plugin needed
3. **Result pattern** — All operations return Result<T, E>, chainable with onSuccess/onFailure
4. **Atomic updates** — SessionStorage.set() updates all tokens at once
5. **Skip auth endpoints** — Prevent loops by checking if URL contains "auth/"
6. **Platform abstraction** — HttpClientFactory + platform-specific engines handle OS differences
