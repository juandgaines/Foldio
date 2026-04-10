package com.plcoding.foldio

import android.app.Application
import com.plcoding.foldio.core.di.initKoin
import org.koin.android.ext.koin.androidContext

/**
 * Application entry point for Android.
 *
 * Initializes the Koin dependency injection graph with Android-specific configuration
 * (providing the application [android.content.Context] to platform modules).
 *
 * Registered in AndroidManifest.xml via `android:name=".FoldioApplication"`.
 */
class FoldioApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        initKoin {
            androidContext(this@FoldioApplication)
        }
    }
}
