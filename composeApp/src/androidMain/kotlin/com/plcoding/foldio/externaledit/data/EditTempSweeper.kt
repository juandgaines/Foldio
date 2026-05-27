package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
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
 */
internal class EditTempSweeper(
    editTempStore: EditTempStore,
    dispatchers: DispatcherProvider,
) {
    init {
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            editTempStore.sweepOrphans()
        }
    }
}
