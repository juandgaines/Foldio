package com.plcoding.foldio.core.di

import org.koin.core.module.Module

/**
 * Platform-specific Koin module providing OS-dependent bindings.
 *
 * Each platform (Android, iOS) provides its own `actual` implementation registering:
 * - DatabaseFactory (Android needs Context, iOS needs nothing)
 * - NetworkObserver (Android needs Context for ConnectivityManager, iOS uses NWPathMonitor)
 * - CryptoProvider (Android uses Keystore, iOS uses Keychain + CryptoKit)
 *
 * These will be populated as steps 0.3 and 0.4 are implemented.
 */
expect val platformModule: Module
