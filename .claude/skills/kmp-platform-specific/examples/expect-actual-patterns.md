# Expect/Actual Implementation Examples

## ConnectivityObserver Pattern

### Common Interface

```kotlin
// core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/ConnectivityObserver.kt

package com.yourcompany.core.domain.util

import kotlinx.coroutines.flow.Flow

interface ConnectivityObserver {
    val isOnline: Flow<Boolean>
}
```

### Android Implementation

```kotlin
// core/data/src/androidMain/kotlin/com/yourcompany/core/data/observer/ConnectivityObserverImpl.kt

package com.yourcompany.core.data.observer

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import com.yourcompany.core.domain.util.ConnectivityObserver

class ConnectivityObserverImpl(
    private val context: Context
) : ConnectivityObserver {

    override val isOnline: Flow<Boolean> = callbackFlow {
        val connectivityManager = context.getSystemService<ConnectivityManager>()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                trySend(true)
            }

            override fun onLost(network: android.net.Network) {
                trySend(false)
            }
        }

        connectivityManager?.registerDefaultNetworkCallback(callback)

        awaitClose {
            connectivityManager?.unregisterNetworkCallback(callback)
        }
    }
}
```

### iOS Implementation

```kotlin
// core/data/src/iosMain/kotlin/com/yourcompany/core/data/observer/ConnectivityObserverImpl.kt

package com.yourcompany.core.data.observer

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import platform.Network.NWPath
import platform.Network.NWPathMonitor
import platform.darwin.dispatch_get_main_queue
import com.yourcompany.core.domain.util.ConnectivityObserver

class ConnectivityObserverImpl : ConnectivityObserver {

    override val isOnline: Flow<Boolean> = callbackFlow {
        val monitor = NWPathMonitor()

        monitor.setUpdateHandler { path: NWPath ->
            trySend(path.status == platform.Network.NWPathStatusSatisfied)
        }

        monitor.setQueue(dispatch_get_main_queue())
        monitor.start()

        awaitClose { monitor.cancel() }
    }
}
```

### Desktop Implementation

```kotlin
// core/data/src/desktopMain/kotlin/com/yourcompany/core/data/observer/ConnectivityObserverImpl.kt

package com.yourcompany.core.data.observer

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.net.InetSocketAddress
import java.net.Socket
import com.yourcompany.core.domain.util.ConnectivityObserver

class ConnectivityObserverImpl : ConnectivityObserver {

    override val isOnline: Flow<Boolean> = flow {
        while (true) {
            val isOnline = isInternetAvailable()
            emit(isOnline)
            delay(5000)  // Poll every 5 seconds
        }
    }

    private fun isInternetAvailable(): Boolean {
        return try {
            val socket = Socket()
            socket.connect(InetSocketAddress("8.8.8.8", 53), 2000)
            socket.close()
            true
        } catch (e: Exception) {
            false
        }
    }
}
```

## platformSafeCall Pattern

### Common Definition

```kotlin
// core/data/src/commonMain/kotlin/com/yourcompany/core/data/util/SafeCall.kt

package com.yourcompany.core.data.util

import com.yourcompany.core.domain.util.DataError
import com.yourcompany.core.domain.util.Result

suspend inline fun <T> safeCall(
    call: suspend () -> T
): Result<T, DataError.Remote> {
    return try {
        Result.Success(call())
    } catch (e: Exception) {
        Result.Failure(e.toPlatformDataError())
    }
}

expect fun Exception.toPlatformDataError(): DataError.Remote
```

### Android Implementation

```kotlin
// core/data/src/androidMain/kotlin/com/yourcompany/core/data/util/SafeCall.kt

package com.yourcompany.core.data.util

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.RedirectResponseException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.http.HttpStatusCode
import com.yourcompany.core.domain.util.DataError
import java.net.UnknownHostException

actual fun Exception.toPlatformDataError(): DataError.Remote {
    return when (this) {
        is ConnectTimeoutException -> DataError.Remote.TIMEOUT
        is SocketTimeoutException -> DataError.Remote.TIMEOUT
        is UnknownHostException -> DataError.Remote.NO_INTERNET
        is ClientRequestException -> {
            when (response.status) {
                HttpStatusCode.BadRequest -> DataError.Remote.BAD_REQUEST
                HttpStatusCode.Unauthorized -> DataError.Remote.UNAUTHORIZED
                HttpStatusCode.Conflict -> DataError.Remote.CONFLICT
                HttpStatusCode.Gone -> DataError.Remote.NOT_FOUND
                HttpStatusCode.TooManyRequests -> DataError.Remote.RATE_LIMITED
                HttpStatusCode.InternalServerError -> DataError.Remote.INTERNAL_SERVER_ERROR
                else -> DataError.Remote.UNKNOWN
            }
        }
        is RedirectResponseException -> DataError.Remote.REDIRECT
        is ServerResponseException -> DataError.Remote.SERVER_ERROR
        else -> DataError.Remote.UNKNOWN
    }
}
```

### iOS Implementation

```kotlin
// core/data/src/iosMain/kotlin/com/yourcompany/core/data/util/SafeCall.kt

package com.yourcompany.core.data.util

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.http.HttpStatusCode
import com.yourcompany.core.domain.util.DataError
import platform.Foundation.NSError
import platform.Foundation.NSURLErrorNotConnectedToInternet
import platform.Foundation.NSURLErrorTimedOut

actual fun Exception.toPlatformDataError(): DataError.Remote {
    return when (this) {
        is ClientRequestException -> {
            when (response.status) {
                HttpStatusCode.BadRequest -> DataError.Remote.BAD_REQUEST
                HttpStatusCode.Unauthorized -> DataError.Remote.UNAUTHORIZED
                HttpStatusCode.Conflict -> DataError.Remote.CONFLICT
                HttpStatusCode.Gone -> DataError.Remote.NOT_FOUND
                HttpStatusCode.TooManyRequests -> DataError.Remote.RATE_LIMITED
                HttpStatusCode.InternalServerError -> DataError.Remote.INTERNAL_SERVER_ERROR
                else -> DataError.Remote.UNKNOWN
            }
        }
        is ServerResponseException -> DataError.Remote.SERVER_ERROR
        else -> {
            if (this is NSError) {
                when (code) {
                    NSURLErrorNotConnectedToInternet -> DataError.Remote.NO_INTERNET
                    NSURLErrorTimedOut -> DataError.Remote.TIMEOUT
                    else -> DataError.Remote.UNKNOWN
                }
            } else {
                DataError.Remote.UNKNOWN
            }
        }
    }
}
```

### Desktop (JVM) Implementation

```kotlin
// core/data/src/jvmCommonMain/kotlin/com/yourcompany/core/data/util/SafeCall.kt

package com.yourcompany.core.data.util

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.http.HttpStatusCode
import com.yourcompany.core.domain.util.DataError
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

actual fun Exception.toPlatformDataError(): DataError.Remote {
    return when (this) {
        is ConnectException -> DataError.Remote.NO_INTERNET
        is SocketTimeoutException -> DataError.Remote.TIMEOUT
        is UnknownHostException -> DataError.Remote.NO_INTERNET
        is ClientRequestException -> {
            when (response.status) {
                HttpStatusCode.BadRequest -> DataError.Remote.BAD_REQUEST
                HttpStatusCode.Unauthorized -> DataError.Remote.UNAUTHORIZED
                HttpStatusCode.Conflict -> DataError.Remote.CONFLICT
                HttpStatusCode.Gone -> DataError.Remote.NOT_FOUND
                HttpStatusCode.TooManyRequests -> DataError.Remote.RATE_LIMITED
                HttpStatusCode.InternalServerError -> DataError.Remote.INTERNAL_SERVER_ERROR
                else -> DataError.Remote.UNKNOWN
            }
        }
        is ServerResponseException -> DataError.Remote.SERVER_ERROR
        else -> DataError.Remote.UNKNOWN
    }
}
```

## Platform-Specific DI Modules

### Platform HTTP Client Engine

**commonMain:**
```kotlin
// core/data/src/commonMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import io.ktor.client.engine.HttpClientEngine

expect val platformNetworkingModule: org.koin.core.module.Module
```

**androidMain:**
```kotlin
// core/data/src/androidMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import io.ktor.client.engine.okhttp.OkHttp
import org.koin.dsl.module

actual val platformNetworkingModule = module {
    single { OkHttp.create() }
}
```

**iosMain:**
```kotlin
// core/data/src/iosMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import io.ktor.client.engine.darwin.Darwin
import org.koin.dsl.module

actual val platformNetworkingModule = module {
    single { Darwin.create() }
}
```

**desktopMain:**
```kotlin
// core/data/src/desktopMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import io.ktor.client.engine.okhttp.OkHttp
import org.koin.dsl.module

actual val platformNetworkingModule = module {
    single { OkHttp.create() }
}
```

## Logging Abstraction

```kotlin
// core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/Logger.kt

package com.yourcompany.core.domain.util

expect object Logger {
    fun d(tag: String, message: String)
    fun e(tag: String, message: String, throwable: Throwable? = null)
    fun i(tag: String, message: String)
    fun w(tag: String, message: String)
}
```

**Android:**
```kotlin
// core/domain/src/androidMain/kotlin/com/yourcompany/core/domain/util/Logger.kt

package com.yourcompany.core.domain.util

import android.util.Log

actual object Logger {
    actual fun d(tag: String, message: String) {
        Log.d(tag, message)
    }

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        Log.e(tag, message, throwable)
    }

    actual fun i(tag: String, message: String) {
        Log.i(tag, message)
    }

    actual fun w(tag: String, message: String) {
        Log.w(tag, message)
    }
}
```

**iOS:**
```kotlin
// core/domain/src/iosMain/kotlin/com/yourcompany/core/domain/util/Logger.kt

package com.yourcompany.core.domain.util

import platform.Foundation.NSLog

actual object Logger {
    actual fun d(tag: String, message: String) {
        NSLog("[DEBUG] $tag: $message")
    }

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        NSLog("[ERROR] $tag: $message ${throwable?.message ?: ""}")
    }

    actual fun i(tag: String, message: String) {
        NSLog("[INFO] $tag: $message")
    }

    actual fun w(tag: String, message: String) {
        NSLog("[WARN] $tag: $message")
    }
}
```

**Desktop:**
```kotlin
// core/domain/src/desktopMain/kotlin/com/yourcompany/core/domain/util/Logger.kt

package com.yourcompany.core.domain.util

actual object Logger {
    actual fun d(tag: String, message: String) {
        println("[DEBUG] $tag: $message")
    }

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        System.err.println("[ERROR] $tag: $message")
        throwable?.printStackTrace(System.err)
    }

    actual fun i(tag: String, message: String) {
        println("[INFO] $tag: $message")
    }

    actual fun w(tag: String, message: String) {
        println("[WARN] $tag: $message")
    }
}
```
