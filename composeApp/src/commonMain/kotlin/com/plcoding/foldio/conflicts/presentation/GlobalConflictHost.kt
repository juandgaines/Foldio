package com.plcoding.foldio.conflicts.presentation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_detected_foreground_snackbar_generic
import foldio.composeapp.generated.resources.conflict_resolve_action
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * App-global conflict surfacing (Issue #1 — offline-edit data-loss visibility).
 *
 * The conflict modal was only reachable from the Sync screen (`AC-W5p-B-048`),
 * so an offline-edit 409 conflict was invisible elsewhere ("no conflict
 * appears"). This raises that same WARNING-snackbar + "Resolve" prompt app-wide
 * off the durable `observeConflicts()` feed. [isActive] gates to the unlocked
 * shell. De-dup invariant: each fileId surfaces once, then is pruned when it
 * leaves the open feed so a genuinely new conflict on it can re-surface.
 */
@Composable
fun GlobalConflictHost(
    snackbarHostState: SnackbarHostState,
    isActive: Boolean,
    onResolveConflict: (fileId: String) -> Unit,
) {
    val conflictRepository = koinInject<ConflictRepository>()
    // Process-composition memory of fileIds already surfaced this session so a
    // durable feed re-emission (it replays the full list on every change) does
    // not re-raise the same prompt. A plain MutableList (not mutableStateListOf):
    // it is only read/written inside the LaunchedEffect coroutine and never drives
    // rendering, so it must not trigger snapshot recompositions (review NOTE-002).
    val surfaced = remember { mutableListOf<String>() }
    val resolveLabel = stringResource(Res.string.conflict_resolve_action)
    val message = stringResource(Res.string.conflict_detected_foreground_snackbar_generic)

    LaunchedEffect(isActive) {
        if (!isActive) return@LaunchedEffect
        conflictRepository.observeConflicts()
            // Only OPEN conflicts — RESOLVED rows are tombstones (mirrors
            // SyncViewModel.observeConflicts' filter).
            .map { conflicts ->
                conflicts
                    .filter {
                        it.status == ConflictRecord.STATUS_DETECTED ||
                            it.status == ConflictRecord.STATUS_RESOLVING
                    }
                    .map { it.fileId }
            }
            .distinctUntilChanged()
            .collect { openIds ->
                // Prune surfaced ids that are no longer open so a later
                // re-conflict on the same file can surface again.
                surfaced.retainAll { it in openIds }
                val next = openIds.firstOrNull { it !in surfaced } ?: return@collect
                surfaced.add(next)
                // No preemptive dismiss() — rootSnackbarHostState is shared with
                // session/quota/edit-error producers; showSnackbar suspends until
                // any active snackbar finishes, so the conflict prompt queues
                // behind it rather than silently dropping it (review MINOR-002).
                val result = snackbarHostState.showSnackbar(
                    FoldioSnackbarVisuals(
                        message = message,
                        kind = FoldioSnackbarKind.WARNING,
                        actionLabel = resolveLabel,
                    ),
                )
                if (result == SnackbarResult.ActionPerformed) onResolveConflict(next)
            }
    }
}
