import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.screenshot)
}

// feature/api-key-auth — pull the backend `x-api-key` value from local.properties
// (untracked) into BuildConfig.API_KEY so the shared HTTP client can attach it
// on every outbound request. Mirrors the Tasky Android app's flow:
//   local.properties → BuildConfig.API_KEY → ApiKeyInterceptor.
// Empty fallback keeps fresh checkouts compiling; in that state the server's
// ApiKeyAuthFilter will (correctly) return 401 until a real key is provisioned.
val foldioApiKey: String = providers
    .fileContents(rootProject.layout.projectDirectory.file("local.properties"))
    .asText
    .orNull
    ?.lineSequence()
    ?.firstOrNull { it.startsWith("FOLDIO_API_KEY=") }
    ?.substringAfter('=')
    ?.trim()
    ?: System.getenv("FOLDIO_API_KEY")
    ?: ""

android {
    namespace = "com.plcoding.foldio"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.plcoding.foldio"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "API_KEY", "\"$foldioApiKey\"")
    }
    // Required so `BuildConfig.DEBUG` is generated and readable from FoldioApplication.
    // AGP 8+ disables BuildConfig generation by default to speed up builds.
    buildFeatures {
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // Required BOTH here AND in gradle.properties — the plugin needs the global
    // flag to apply and the module-level flag to create the screenshotTest source set.
    experimentalProperties["android.experimental.enableScreenshotTest"] = true

    // The Compose Preview Screenshot Testing plugin reuses AGP's
    // GenerateTestConfig task (the same one Robolectric drives). That task
    // requires the screenshotTest variant's merged manifest to be wired up;
    // enabling android resources for unit tests is what triggers the manifest
    // merge for JVM-side test configs. Required for IDE preview render paths.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// ---------------------------------------------------------------------------
// Workaround: Compose Preview Screenshot Testing plugin (alpha14) doesn't
// wire `testConfigInputs.mergedManifest` on the per-variant
// `generate*ScreenshotTestConfig` tasks. AGP 9.1.0's strict task input
// validation then fails configuration with:
//
//   property 'testConfigInputs.mergedManifest' doesn't have a configured value.
//
// The `update*ScreenshotTest` and `validate*ScreenshotTest` task pipelines
// don't depend on this property, but Android Studio sync / IDE preview render
// paths trigger the `generate*ScreenshotTestConfig` task and surface the
// error to the user. We point the property at the main variant's already-
// processed manifest so the validation passes; the screenshot plugin
// doesn't actually consume the manifest for layoutlib rendering.
// Remove when the plugin upgrades to alpha15+ with proper variant wiring.
// ---------------------------------------------------------------------------
// The `generate*ScreenshotTestConfig` task is structurally broken in
// screenshot plugin 0.0.1-alpha14: the AGP `GenerateTestConfig.testConfigInputs`
// field is `lateinit` and the plugin never initialises it, so the task always
// fails validation with:
//
//   property 'testConfigInputs.mergedManifest' doesn't have a configured value.
//
// The actual screenshot test pipeline (`update*ScreenshotTest`,
// `validate*ScreenshotTest`) doesn't depend on this task — it's a dead branch
// AGP creates for Robolectric-style unit tests that the screenshot plugin
// inherits but doesn't use. Skip it via `onlyIf { false }` so the task is
// reported as SKIPPED instead of failing the build whenever AGP, the IDE, or
// `./gradlew check`-style aggregate tasks pull it into the graph.
//
// Remove when the screenshot plugin upgrades past alpha14 with proper variant
// wiring.
tasks.matching { it.name.endsWith("ScreenshotTestConfig") }.configureEach {
    onlyIf("screenshot plugin alpha14 leaves testConfigInputs uninitialised — task is unused on the screenshot test path") { false }
    enabled = false
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.fragment)
    implementation(libs.koin.android)
    implementation(libs.google.material)
    debugImplementation(libs.compose.uiTooling)
    // Compose UI test manifest must be on the *debug runtime* classpath (not
    // testImplementation) so AGP's manifest merger pulls in the
    // `ComponentActivity` host that `createComposeRule()` launches via
    // `ActivityScenario`. Without it Robolectric raises
    // "Unable to resolve activity for Intent ... ComponentActivity".
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    screenshotTestImplementation(libs.screenshot.validation.api)
    screenshotTestImplementation(libs.compose.uiTooling)
    screenshotTestImplementation(projects.composeApp)
    screenshotTestImplementation(libs.compose.material3)
    screenshotTestImplementation(libs.compose.foundation)
    screenshotTestImplementation(libs.compose.ui)
    // UPG-013: needed by Upg013SelectionTopBarWithMoveDarkPreview to reference
    // Icons.AutoMirrored.Default.DriveFileMove / Icons.Default.{Close,Delete}
    // directly from the screenshotTest source set (composeApp's icon dep is
    // `implementation` scope and not transitively visible here).
    screenshotTestImplementation(compose.materialIconsExtended)
    screenshotTestImplementation(libs.paging.common)
    screenshotTestImplementation(libs.paging.compose)

    // Unit tests for the platform-backed Argon2id KDF actual. Lives in
    // `androidApp/src/test/` because the new `com.android.kotlin.multiplatform.library`
    // plugin used in :composeApp does not generate Android JVM unit-test
    // tasks (only iosSimulatorArm64Test). Kept JVM-only since BouncyCastle
    // is the underlying engine and is not iOS-compatible.
    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // ---------------------------------------------------------------------
    // Track B — Compose UI + Navigation test infrastructure
    // ---------------------------------------------------------------------
    // The :composeApp module uses `com.android.kotlin.multiplatform.library`
    // which does NOT generate JVM unit-test tasks for android (only
    // iosSimulatorArm64Test). Compose UI + Navigation tests therefore live
    // here in :androidApp where `com.android.application` provides a real
    // `test` (JVM) source set with Robolectric support.
    //
    // We pull :composeApp via `testImplementation(projects.composeApp)` so
    // tests can address the production screens (FileBrowserScreen, HomeNavGraph)
    // they exercise.
    testImplementation(projects.composeApp)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4.android)
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.androidx.testExt.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.assertk)
    // Pull the Compose surfaces the tests render. Compose Multiplatform's
    // material3 / ui artifacts are not transitively exposed by :composeApp
    // (those deps are `implementation` scope), so re-declare what the tests
    // touch directly.
    testImplementation(libs.compose.material3)
    testImplementation(libs.compose.foundation)
    testImplementation(libs.compose.ui)
    testImplementation(libs.navigation.compose)
    testImplementation(libs.paging.common)
    testImplementation(libs.paging.compose)
    // FileBrowserScreenTest builds sample `Item`s — needs Instant directly.
    testImplementation(libs.kotlinx.datetime)
}
