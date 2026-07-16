package com.plcoding.foldio

import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController() = ComposeUIViewController(
    configure = {
        // Idempotent — on a normal foreground launch the AppDelegate's
        // `didFinishLaunchingWithOptions` has usually already started Koin; on a scene recreate /
        // hot reload this is a guarded no-op. See [startKoinIfNeeded] for why the AppDelegate is the
        // load-bearing call (background relaunch delivers no scene).
        startKoinIfNeeded()
    }
) {
    App()
}
