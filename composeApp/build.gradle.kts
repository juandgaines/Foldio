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

        // Wire up the instrumented-test compilation. The KMP Android library
        // plugin doesn't create a `deviceTest` compilation unless one is
        // explicitly requested. The resulting source-set name is
        // `androidDeviceTest` (= "android" + capitalize("deviceTest")) — see
        // KotlinMultiplatformAndroidPlugin.Companion.getNamePrefixedWithAndroidTarget.
        // Dependencies for this set are declared via
        // `sourceSets.getByName("androidDeviceTest").dependencies { ... }`
        // below.
        // Note: we deliberately do NOT set `sourceSetTreeName = "test"` here.
        // Doing so makes the deviceTest source set inherit from `commonTest`,
        // which then pulls every JVM-only test class (HomeViewModelTest,
        // MainViewModelTest, etc. — many of which use backtick-quoted names
        // with spaces) into the device-test classpath. D8 then refuses to
        // dex them with "Space characters in SimpleName ... are not allowed
        // prior to DEX version 040". Keeping the default `None` tree means
        // `androidDeviceTest` only sees its own source set, which is exactly
        // what we want for true instrumented tests.
        withDeviceTestBuilder {
            // intentionally unset — see comment above.
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        ios.deploymentTarget = "26.0"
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

    // Clibsodium is vendored as a STATIC-LIBRARY XCFramework (libsodium.a, not a
    // dynamic .framework). The kotlin-cocoapods cinterop hard-codes
    // `linkerOpts = -framework Clibsodium`, which Xcode resolves for the app
    // build but the standalone Kotlin/Native test-binary link cannot — there is
    // no `Clibsodium.framework`, so `linkDebugTest*` failed with
    // `ld: framework 'Clibsodium' not found`, blocking the ENTIRE commonTest
    // suite (iOS is the only commonTest runner in this module).
    //
    // Fix: stage a minimal `Clibsodium.framework` whose binary IS the static
    // libsodium.a for that slice, and add its parent dir to the test binary's
    // `-F` search path so `-framework Clibsodium` resolves at link time. Only
    // the binary matters at link time; headers/modulemap were already consumed
    // by cinterop (compile time).
    val clibsodiumXcframework = project.file(
        "../iosApp/Frameworks/Clibsodium/Clibsodium.xcframework",
    )
    listOf(
        iosArm64() to "ios-arm64_arm64e",
        iosSimulatorArm64() to "ios-arm64_arm64e_x86_64-simulator",
    ).forEach { (iosTarget, slice) ->
        val cap = iosTarget.name.replaceFirstChar { it.uppercase() }
        val frameworkParent = layout.buildDirectory.dir("clibsodiumTestFramework/${iosTarget.name}")
        val stageTask = tasks.register<Copy>("stageClibsodiumTestFramework$cap") {
            from(clibsodiumXcframework.resolve("$slice/libsodium.a"))
            into(frameworkParent.map { it.dir("Clibsodium.framework") })
            rename { "Clibsodium" } // framework binary must match `-framework Clibsodium`
        }
        val testBinary = iosTarget.binaries.getTest("DEBUG")
        testBinary.linkerOpts("-F${frameworkParent.get().asFile.absolutePath}")
        testBinary.linkTaskProvider.configure { dependsOn(stageTask) }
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

            // ProcessLifecycleOwner — app-wide foreground/background signal for
            // AppLifecycleObserver.android.kt (SSE connect/disconnect on lifecycle).
            implementation(libs.androidx.lifecycle.process)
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

            // PR #105 review (juandgaines) — Turbine for Flow assertions in
            // new VM tests. Existing kotlin.test + mutableListOf assertions
            // stay (cost > benefit to bulk-migrate), but new tests adopt
            // Turbine for cleaner sequential-event assertions.
            implementation(libs.turbine)
        }
        // Instrumented-test deps. Source set is named `androidDeviceTest` —
        // it doesn't appear as a typesafe accessor on `sourceSets` because the
        // KMP plugin registers the compilation lazily. Use `getByName(...)`.
        // These dependencies are NOT shipped in production: they're only on
        // the `androidDeviceTest` classpath which feeds into the test APK,
        // never into the main library AAR or `:androidApp:assembleRelease`.
        getByName("androidDeviceTest").dependencies {
            implementation(libs.kotlin.testJunit)
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.core.ktx)
            implementation(libs.androidx.test.rules)
            implementation(libs.androidx.testExt.junit.ktx)
            implementation(libs.androidx.work.testing)
            implementation(libs.kotlinx.coroutines.test)

            // Real on-device Room: the bundled SQLite driver lets an
            // instrumented test open a plain (non-SQLCipher) FoldioDatabase via
            // `setDriver(BundledSQLiteDriver())`, and MigrationTestHelper
            // (room-testing) drives a real schema upgrade on a real DB file.
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.androidx.room.testing)

            // Real DataStore IO in the Settings integration test.
            implementation(libs.androidx.datastore.preferences.core)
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
