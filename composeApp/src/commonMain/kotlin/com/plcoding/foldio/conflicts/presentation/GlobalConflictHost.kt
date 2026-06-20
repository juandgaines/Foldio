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
 * The conflict-resolution modal ([ConflictResolutionScreen] via the
 * `dialog<ConflictResolutionRoute>` route) is only ever reachable today by
 * tapping a row on the **Sync** screen or via the Sync VM's foreground
 * "conflict detected" snackbar (`AC-W5p-B-048`). Both fire only while
 * `SyncViewModel` is active — so an offline-edit 409 that synthesises a
 * `ConflictRecord` while the user is on Home/Files is invisible until they
 * happen to open Sync ("no conflict appears"). The conflict row is durable
 * (it persists in Room), but the user is never prompted.
 *
 * This host mirrors the established `AC-W5p-B-048` pattern app-wide: from any
 * authed, unlocked shell screen it raises a one-time WARNING snackbar with a
 * "Resolve" action the moment a NEW open conflict appears, routing the tap to
 * the existing modal via [onResolveConflict]. It re-uses the durable
 * `observeConflicts()` feed, so it needs no new state plumbing.
 *
 * De-dup contract: each fileId is surfaced at most once per session; the
 * surfaced set is pruned of ids that leave the open feed (resolved here or on
 * another device), so a genuinely new later conflict on the same file
 * re-surfaces. Dismissing the snackbar (no "Resolve" tap) leaves the conflict
 * on the Sync screen + the durable feed — never silently dropped.
 *
 * @param snackbarHostState the root host (App.kt) so the prompt shows over any
 *   shell screen.
 * @param isActive `true` only on the authed + unlocked shell — gates so a
 *   conflict that arrives while locked / logged-out isn't surfaced before the
 *   user can act on it; flipping it true (post-unlock) restarts collection.
 * @param onResolveConflict invoked with the conflict's fileId when the user
 *   taps "Resolve"; the host maps it to `ConflictResolutionRoute`.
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
