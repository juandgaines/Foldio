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
 * Background sweepers run without any wiring here — each is a `createdAtStart`
 * Koin `single` constructed during [initKoin]:
 *  - External-Edit's orphaned-temp sweeper (ADR-020).
 *  - Edit-envelope warm-cache cold-start sweeper (ADR-026 §7, trigger #1).
 *  - Edit-envelope warm-cache 24 h periodic Worker (ADR-026 §7, trigger #2)
 *    is enqueued by `EditEnvelopeSweeperScheduler` via the same
 *    `createdAtStart` pattern — Worker registration is Android-specific
 *    (no Koin equivalent) and idempotent via `ExistingPeriodicWorkPolicy.KEEP`.
 */
class FoldioApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        initKoin(
            isDebug = BuildConfig.DEBUG,
            apiKey = BuildConfig.API_KEY,
        ) {
            androidContext(this@FoldioApplication)
        }
    }
}
