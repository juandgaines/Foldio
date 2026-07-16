package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Boot-time orphan sweep for External-Edit temps (ADR-020). Bound as a
 * `createdAtStart` Koin `single` so it's constructed during `initKoin` — its
 * [init] launches the [EditTempStore.sweepOrphans] directory walk on the IO
 * dispatcher, reclaiming decrypted plaintext left behind by an editor that
 * crashed or never closed the file.
 *
 * Lives in the composeApp module (not `androidApp`) so [EditTempStore] stays
 * `internal`, matching every other Android platform store. The sweep is
 * fire-and-forget — failures are logged inside the store and never block boot.
 *
 * Uses the injected process-lifetime [applicationScope] (Koin
 * `ApplicationScopeQualifier`, the same scope the SSE dispatcher uses) rather
 * than a floating `CoroutineScope(...)`, so the sweep is structured-concurrency
 * clean (WARN-002) — it's cancelled with the app scope instead of leaking an
 * orphan Job.
 */
internal class EditTempSweeper(
    editTempStore: EditTempStore,
    applicationScope: CoroutineScope,
    dispatchers: DispatcherProvider,
) {
    init {
        applicationScope.launch(dispatchers.io) {
            // Issue 1 — sweepOrphans itself preserves temps whose offline save-back
            // is still queued (a pending local edit, not an orphan).
            editTempStore.sweepOrphans()
        }
    }
}
