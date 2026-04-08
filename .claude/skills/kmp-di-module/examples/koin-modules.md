# Koin Module Examples

## Presentation Module

```kotlin
// auth/presentation/src/commonMain/kotlin/com/yourcompany/auth/presentation/di/AuthPresentationModule.kt

package com.yourcompany.auth.presentation.di

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import com.yourcompany.auth.presentation.login.LoginViewModel
import com.yourcompany.auth.presentation.register.RegisterViewModel
import com.yourcompany.auth.presentation.resetpassword.ResetPasswordViewModel

val authPresentationModule = module {
    viewModelOf(::LoginViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::ResetPasswordViewModel)
}
```

## Data Module

```kotlin
// auth/data/src/commonMain/kotlin/com/yourcompany/auth/data/di/AuthDataModule.kt

package com.yourcompany.auth.data.di

import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module
import com.yourcompany.auth.data.network.KtorAuthService
import com.yourcompany.auth.domain.AuthService
import com.yourcompany.auth.data.repository.AuthRepositoryImpl
import com.yourcompany.auth.domain.AuthRepository

val authDataModule = module {
    singleOf(::KtorAuthService, bind = AuthService::class)
    singleOf(::AuthRepositoryImpl, bind = AuthRepository::class)
}
```

## Platform-Specific Module (Network Engine)

### common:

```kotlin
// core/data/src/commonMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import org.koin.dsl.module
import io.ktor.client.engine.HttpClientEngine

expect val platformNetworkingModule: org.koin.core.module.Module
```

### androidMain:

```kotlin
// core/data/src/androidMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import org.koin.dsl.module
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.HttpClientEngine

actual val platformNetworkingModule = module {
    single<HttpClientEngine> { OkHttp.create() }
}
```

### iosMain:

```kotlin
// core/data/src/iosMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import org.koin.dsl.module
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.HttpClientEngine

actual val platformNetworkingModule = module {
    single<HttpClientEngine> { Darwin.create() }
}
```

### desktopMain:

```kotlin
// core/data/src/desktopMain/kotlin/com/yourcompany/core/data/di/NetworkingModule.kt

package com.yourcompany.core.data.di

import org.koin.dsl.module
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.HttpClientEngine

actual val platformNetworkingModule = module {
    single<HttpClientEngine> { OkHttp.create() }
}
```

## Database Module

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/di/ChatDatabaseModule.kt

package com.yourcompany.chat.database.di

import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import com.yourcompany.chat.database.DatabaseFactory
import com.yourcompany.chat.database.dao.ChatMessageDao

val chatDatabaseModule = module {
    single { DatabaseFactory().createDatabase() }
    singleOf(::ChatMessageDao)
}
```

## Platform Storage Module (DataStore)

### common:

```kotlin
// core/data/src/commonMain/kotlin/com/yourcompany/core/data/di/StorageModule.kt

package com.yourcompany.core.data.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences

expect val platformStorageModule: org.koin.core.module.Module
```

### androidMain:

```kotlin
// core/data/src/androidMain/kotlin/com/yourcompany/core/data/di/StorageModule.kt

package com.yourcompany.core.data.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

actual val platformStorageModule = module {
    single { androidContext().dataStore }
}
```

### iosMain:

```kotlin
// core/data/src/iosMain/kotlin/com/yourcompany/core/data/di/StorageModule.kt

package com.yourcompany.core.data.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import org.koin.dsl.module
import platform.Foundation.NSUserDefaults

actual val platformStorageModule = module {
    single {
        NSUserDefaults.standardUserDefaults()
    }
}
```

## CoroutineScope Registration

```kotlin
// composeApp/src/commonMain/kotlin/com/yourcompany/.../di/CoroutineScopeModule.kt

package com.yourcompany.app.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val coroutineScopeModule = module {
    single {
        CoroutineScope(SupervisorJob())
    }
}
```

## Assembly in initKoin

```kotlin
// composeApp/src/commonMain/kotlin/com/yourcompany/.../di/InitKoin.kt

package com.yourcompany.app.di

import org.koin.core.context.startKoin
import com.yourcompany.core.data.di.coreDataModule
import com.yourcompany.core.data.di.platformNetworkingModule
import com.yourcompany.core.data.di.platformStorageModule
import com.yourcompany.auth.presentation.di.authPresentationModule
import com.yourcompany.auth.data.di.authDataModule
import com.yourcompany.chat.presentation.di.chatPresentationModule
import com.yourcompany.chat.data.di.chatDataModule
import com.yourcompany.chat.database.di.chatDatabaseModule

fun initKoin() {
    startKoin {
        modules(
            // Shared core
            coreDataModule,
            coroutineScopeModule,
            // Platform-specific
            platformNetworkingModule,
            platformStorageModule,
            // Auth feature
            authPresentationModule,
            authDataModule,
            // Chat feature
            chatPresentationModule,
            chatDataModule,
            chatDatabaseModule
        )
    }
}
```

Called in `App.kt`:
```kotlin
@Composable
fun App() {
    initKoin()  // Or in Application.onCreate() on Android
    // ... rest of app
}
```
