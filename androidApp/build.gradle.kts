import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.screenshot)
}

android {
    namespace = "com.plcoding.foldio"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.plcoding.foldio"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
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
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.androidx.activity.compose)
    implementation(libs.koin.android)
    implementation(libs.google.material)
    debugImplementation(libs.compose.uiTooling)
    screenshotTestImplementation(libs.screenshot.validation.api)
    screenshotTestImplementation(libs.compose.uiTooling)
    screenshotTestImplementation(projects.composeApp)
    screenshotTestImplementation(libs.compose.material3)
    screenshotTestImplementation(libs.compose.foundation)
    screenshotTestImplementation(libs.compose.ui)
    screenshotTestImplementation(libs.paging.common)
    screenshotTestImplementation(libs.paging.compose)
}
