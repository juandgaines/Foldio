package com.plcoding.foldio.upload.data

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools

/**
 * Swift → Kotlin entry point for the PR4b upload transfer's FOREGROUND resume, called from
 * iOSApp.swift on `scenePhase == .active` (flat `IosUploadResumeBridgeKt.resumeUploads` surface),
 * next to `resumeExports()`. Re-enqueues any IN_FLIGHT `pending_uploads` chunk from its durable
 * `lastSuccessfulChunk + 1` after refreshing the token (the §2.5 background-401 recovery). The
 * background-relaunch completion delivery routes through the ARCH-001 `handleEvents` bridge instead.
 */
fun resumeUploads() {
    val koin = KoinPlatformTools.defaultContext().getOrNull() ?: return
    val engine = koin.get<IosUploadEngine>()
    val dispatchers = koin.get<DispatcherProvider>()
    val scope = koin.get<CoroutineScope>(qualifier = ApplicationScopeQualifier)
    scope.launch(dispatchers.io) {
        // In-app progress bar now covers active uploads — clear any lingering ongoing OS banners first.
        engine.clearOngoingNotifications()
        engine.resumeInterrupted()
    }
}
