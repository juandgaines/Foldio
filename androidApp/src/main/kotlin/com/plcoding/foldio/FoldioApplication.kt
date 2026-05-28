package com.plcoding.foldio

import android.app.Application
import com.plcoding.foldio.core.di.initKoin
import org.koin.android.ext.koin.androidContext

/**
 * Application entry point for Android.
 *
 * Initializes the Koin dependency injection graph with Android-specific configuration
 * (providing the application [android.content.Context] to platform modules and the
 * debug-build flag so the shared HTTP client can enable body logging locally).
 *
 * Registered in AndroidManifest.xml via `android:name=".FoldioApplication"`.
 *
 * External-Edit's orphaned-temp sweep (ADR-020) runs without any wiring here:
 * its sweeper is a `createdAtStart` Koin `single` constructed during
 * [initKoin], so the directory walk fires at boot inside the composeApp module
 * — keeping the platform store `internal` to that module.
 */
class FoldioApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        initKoin(
            isDebug = BuildConfig.DEBUG,
        ) {
            androidContext(this@FoldioApplication)
        }
    }
}
