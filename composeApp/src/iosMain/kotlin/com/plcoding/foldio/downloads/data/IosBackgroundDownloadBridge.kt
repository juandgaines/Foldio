package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools

/**
 * Swift → Kotlin FOREGROUND / cold-start resume, called from iOSApp.swift on `scenePhase == .active`
 * (alongside `resumeExports()`). Drives pending download rows via [IosDownloadEngine.resumeInterrupted]
 * — resume-from-offset (persisted URLSession resume-data) any transfer a USER force-quit killed, and
 * recover QUEUED rows whose task never got created (OS suspend/terminate is covered by nsurlsessiond +
 * the handleEvents bridge). Cheap no-op when no rows are pending.
 */
fun resumeDownloads() {
    val koin = KoinPlatformTools.defaultContext().getOrNull() ?: return
    val engine = koin.get<IosDownloadEngine>()
    val dispatchers = koin.get<DispatcherProvider>()
    // Owned, cancellable application scope from Koin — never a floating GlobalScope.
    val scope = koin.get<CoroutineScope>(qualifier = ApplicationScopeQualifier)
    scope.launch(dispatchers.io) {
        // In-app Sync bar now covers active downloads — clear any lingering ongoing OS banners first.
        engine.clearOngoingNotifications()
        engine.resumeInterrupted()
    }
}
