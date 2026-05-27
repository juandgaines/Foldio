package com.plcoding.foldio.externaledit.di

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Program-scaffold stub. The External-Edit feature (D) fills this with the
 * edit-orchestration ViewModel + common-side wiring; the Android
 * `DocumentsProvider` + actuals are bound in `platformModule.android`
 * (ADR-020). Registered in [com.plcoding.foldio.core.di.initKoin] up front so
 * D only edits this file (commonMain side).
 */
val externalEditModule: Module = module {
}
