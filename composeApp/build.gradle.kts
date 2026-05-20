import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlinNativeCocoapods)
}

kotlin {
    android {
        namespace = "com.plcoding.foldio.library"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        experimentalProperties["android.experimental.kmp.enableAndroidResources"] = true

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    iosArm64()
    iosSimulatorArm64()

    cocoapods {
        summary = "Shared KMP code for Foldio"
        homepage = "https://github.com/PL-Coding-GmbH/Foldio"
        version = "1.0.0"
        ios.deploymentTarget = "18.2"
        podfile = project.file("../iosApp/Podfile")
        framework {
            baseName = "ComposeApp"
            isStatic = true
        }
        pod("SQLCipher") {
            version = libs.versions.sqlcipher.get()
        }
        // libsodium for Argon2id KDF (UPG-001 R1). The trunk-published
        // `libsodium` pod is stuck at 1.0.12 (2017) and fails to compile under
        // Xcode 26.2 with an alignment error in `blake2b-ref.c`. We instead
        // vendor the prebuilt static XCFramework that ships with swift-sodium
        // 0.11.0 (libsodium 1.0.20) and expose it as a local pod from
        // `iosApp/Frameworks/Clibsodium`. PasswordKdf.ios.kt calls
        // `crypto_pwhash` with `crypto_pwhash_ALG_ARGON2ID13` and
        // `randombytes_buf` for salts.
        pod("Clibsodium") {
            source = path(project.file("../iosApp/Frameworks/Clibsodium"))
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)

            // Ktor Android engine
            implementation(libs.ktor.client.okhttp)

            // SQLCipher for database encryption
            implementation(libs.sqlcipher.android)

            // WorkManager for background tasks
            implementation(libs.androidx.work.runtime.ktx)

            // Bundled SQLite for Room (Android)
            implementation(libs.androidx.sqlite.bundled)

            // BouncyCastle Argon2id (UPG-001 R1) — pure-JVM, no native deps;
            // PasswordKdf.android.kt dispatches derive(...) to Dispatchers.IO.
            implementation(libs.bouncycastle.bcprov)

            // BiometricPrompt + BiometricManager (UPG-001 R2) — used by
            // MasterKeyStore.android.kt to gate the biometric-wrapped key.
            implementation(libs.androidx.biometric)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.material3.adaptive)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(compose.materialIconsExtended)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)

            // Ktor
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.client.logging)
            // Ktor SSE: plugin classes (install(SSE), httpClient.sse {}) ship in
            // ktor-client-core in 3.4.2; data classes come transitively via ktor-sse.
            implementation(libs.ktor.serialization.kotlinx.json)

            // Room
            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.room.paging)

            // Kotlinx
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)

            // Coil
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)

            // Navigation
            implementation(libs.navigation.compose)

            // Paging 3
            implementation(libs.paging.common)
            implementation(libs.paging.compose)

            // DataStore
            implementation(libs.androidx.datastore.preferences.core)

            // Kermit — KMP logger (Logcat on Android, print on iOS)
            implementation(libs.kermit)

            // MoKo Permissions — KMP runtime permissions (POST_NOTIFICATIONS / UNUserNotificationCenter).
            implementation(libs.moko.permissions)
            implementation(libs.moko.permissions.compose)
            implementation(libs.moko.permissions.notifications)
        }
        iosMain.dependencies {
            // Ktor iOS engine
            implementation(libs.ktor.client.darwin)

            // Bundled SQLite for Room (iOS)
            implementation(libs.androidx.sqlite.bundled)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.serialization.kotlinx.json)

            // Track B — Compose Multiplatform UI testing. Enables
            // `runComposeUiTest { setContent { ... } }` for stateless DS atoms
            // (e.g. FoldioFab) so the test runs on every KMP target including
            // iosSimulatorArm64Test.
            implementation(libs.compose.ui.test)
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    listOf("kspAndroid", "kspIosArm64", "kspIosSimulatorArm64").forEach {
        add(it, libs.androidx.room.compiler)
    }
}
