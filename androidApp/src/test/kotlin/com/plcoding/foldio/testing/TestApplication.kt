package com.plcoding.foldio.testing

import android.app.Application

/**
 * Empty test Application used by Robolectric Compose UI tests.
 *
 * The production `FoldioApplication.onCreate` calls `initKoin(...)` which
 * eagerly resolves the full DI graph (SyncDispatcher → SyncRepository →
 * Keystore-backed token store, etc.). Robolectric has no AndroidKeyStore,
 * so that boot fails before the test even starts.
 *
 * Each Compose UI test in this source set declares
 * `@Config(application = TestApplication::class)` so Robolectric installs
 * this stub instead. Tests that need Koin can `startKoin { ... }` in a
 * `@Before` themselves.
 */
class TestApplication : Application()
