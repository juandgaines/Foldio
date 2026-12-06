package com.plcoding.foldio.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.navigation
import androidx.navigation.toRoute
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.SnackbarResult
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_detected_foreground_snackbar
import foldio.composeapp.generated.resources.conflict_detected_foreground_snackbar_generic
import foldio.composeapp.generated.resources.conflict_resolve_action
import foldio.composeapp.generated.resources.files_batch_delete_error_plural
import foldio.composeapp.generated.resources.files_batch_delete_error_singular
import foldio.composeapp.generated.resources.files_batch_delete_inflight_plural
import foldio.composeapp.generated.resources.files_batch_delete_inflight_singular
import foldio.composeapp.generated.resources.files_batch_move_error_plural
import foldio.composeapp.generated.resources.files_batch_move_error_singular
import foldio.composeapp.generated.resources.files_batch_move_inflight_plural
import foldio.composeapp.generated.resources.files_batch_move_inflight_singular
import foldio.composeapp.generated.resources.files_batch_move_success
import foldio.composeapp.generated.resources.file_copy_staged_snackbar
import foldio.composeapp.generated.resources.file_paste_inflight_snackbar
import foldio.composeapp.generated.resources.external_download_failed
import foldio.composeapp.generated.resources.external_download_queued
import foldio.composeapp.generated.resources.snackbar_available_offline_started
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.files_batch_retry
import foldio.composeapp.generated.resources.snackbar_upload_failed_template
import foldio.composeapp.generated.resources.snackbar_upload_started_template
import org.jetbrains.compose.resources.getString
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.presentation.filepicker.rememberMultiFilePickerLauncher
import com.plcoding.foldio.upload.presentation.rememberPostNotificationsPermissionRequester
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserAction
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserEvent
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserAdaptiveContainer
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserUploadEvent
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel
import com.plcoding.foldio.filemanagement.presentation.browser.BatchMovePickerDialogHost
import com.plcoding.foldio.filemanagement.presentation.browser.ItemMovePickerHost
import com.plcoding.foldio.filemanagement.presentation.browser.MovePickerDialogHost
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsAction
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsEvent
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsScreen
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsViewModel
import com.plcoding.foldio.filemanagement.presentation.search.SearchEvent
import com.plcoding.foldio.filemanagement.presentation.search.SearchScreen
import com.plcoding.foldio.filemanagement.presentation.search.SearchViewModel
import com.plcoding.foldio.home.presentation.HomeAction
import com.plcoding.foldio.home.presentation.HomeEvent
import com.plcoding.foldio.home.presentation.HomeScreen
import com.plcoding.foldio.home.presentation.HomeViewModel
import com.plcoding.foldio.sync.presentation.SyncEvent
import com.plcoding.foldio.sync.presentation.SyncScreen
import com.plcoding.foldio.sync.presentation.SyncViewModel
import com.plcoding.foldio.settings.presentation.SettingsEvent
import com.plcoding.foldio.settings.presentation.SettingsScreen
import com.plcoding.foldio.settings.presentation.SettingsViewModel
import com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import com.plcoding.foldio.downloads.presentation.offline.OfflineFilesEvent
import com.plcoding.foldio.downloads.presentation.offline.OfflineFilesScreen
import com.plcoding.foldio.downloads.presentation.offline.OfflineFilesViewModel
import com.plcoding.foldio.versioning.presentation.FileVersionsScreenRoot
import com.plcoding.foldio.versioning.presentation.FileVersionsViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Latest-wins snackbar dispatcher shared by the Home / Files / Recents event
 * blocks. `SnackbarHostState.showSnackbar()` suspends for the snackbar's full
 * duration, and `ObserveAsEvents` collects sequentially — so awaiting it inside
 * the collector serialized a burst of events back-to-back (seconds of bottom
 * overlay over the FAB). Instead, each call cancels the in-flight snackbar's job
 * (which dismisses it) and launches the new one, so a burst collapses to the
 * most recent. [onResult] (if supplied) runs with the [SnackbarResult] when the
 * snackbar finishes on its own — used by error snackbars to drive Retry; it is
 * NOT invoked when a newer snackbar cancels this one.
 */
@Composable
private fun rememberSnackbarDispatch(
    hostState: SnackbarHostState,
): (FoldioSnackbarVisuals, ((SnackbarResult) -> Unit)?) -> Unit {
    val scope = rememberCoroutineScope()
    val jobHolder = remember { mutableStateOf<Job?>(null) }
    return remember(hostState, scope) {
        { visuals, onResult ->
            jobHolder.value?.cancel()
            jobHolder.value = scope.launch {
                val result = hostState.showSnackbar(visuals)
                onResult?.invoke(result)
            }
        }
    }
}

fun NavGraphBuilder.homeNavGraph(navController: NavController) {
    navigation<HomeGraph>(startDestination = HomeRoute) {
        composable<HomeRoute> {
            val viewModel = koinViewModel<HomeViewModel>()
            // PR #63 fix-loop-2 — no manual onStart() trigger; the VM's
            // `_state.onStart {}.stateIn(...)` chain bootstraps load +
            // observers the first time the screen subscribes here.
            val state by viewModel.state.collectAsStateWithLifecycle()

            // Issue #182 — per-row action-sheet outcomes surface as snackbars
            // here (mirrors FileBrowser's snackbarHostState wiring). Home
            // didn't previously expose a snackbar host because no action
            // dispatched from Home; now Copy / Move / Download do.
            val snackbarHostState = remember { SnackbarHostState() }
            val showSnackbar = rememberSnackbarDispatch(snackbarHostState)

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    HomeEvent.NavigateToRecents -> {
                        navController.navigate(RecentsRoute)
                    }
                    HomeEvent.NavigateToOperationsQueue -> {
                        // Operations queue surface is wired in R5.
                    }
                    HomeEvent.NavigateToStorageSettings -> {
                        navController.navigate(SettingsRoute)
                    }
                    is HomeEvent.NavigateToFile -> {
                        // Opening a file/folder from Home is a cross-tab jump
                        // INTO the Files tab — not a push onto Home's own
                        // back-stack. All five tabs share one flat HomeGraph, so
                        // a plain push left FileBrowserRoute nested under Home and
                        // wedged the bottom bar (tapping a tab afterward no-opped;
                        // only system Back escaped). Use the same tab-switch nav
                        // options FoldioBottomBar/NavigateToFiles use so the Files
                        // tab is selected and re-selectable; restoreState=false so
                        // the new openParentId is honored instead of restoring the
                        // previously-saved Files location.
                        navController.navigate(
                            FileBrowserRoute(openParentId = event.parentId)
                        ) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = false
                        }
                    }
                    // PR #63 fix-loop-2 — account surface aliases to
                    // Settings until a dedicated Account screen ships.
                    HomeEvent.NavigateToAccount -> {
                        navController.navigate(SettingsRoute)
                    }
                    // Routes to the real Offline Files screen — same destination
                    // as Settings → Offline Files (OfflineFilesRoute). Used by the
                    // Home "Available offline" → See all and the full-error "Go to
                    // Offline files" CTA. Supersedes the earlier file-browser alias
                    // now that the dedicated OfflineFilesScreen ships.
                    HomeEvent.NavigateToOfflineFiles -> {
                        navController.navigate(OfflineFilesRoute)
                    }
                    // PR2 Item 6 — "Create a file" CTA switches to the Files
                    // tab. This is a bottom-nav TAB SWITCH (not a push), so we
                    // use the exact nav options FoldioBottomBar uses for tab
                    // switching: popUpTo the graph start with saveState, plus
                    // launchSingleTop + restoreState. Lands at Files root
                    // (openParentId = null).
                    HomeEvent.NavigateToFiles -> {
                        navController.navigate(FileBrowserRoute(openParentId = null)) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    // Issue #182 — per-row action snackbars. Errors + essential
                    // info only (delete success dropped — the row disappears on
                    // its own). Latest-wins dispatch so a burst can't serialize
                    // and block the UI.
                    // Issue #194 polish-1: stage-time Info snackbar.
                    is HomeEvent.ShowClipboardStagedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.file_copy_staged_snackbar,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    // The one kept "success" — the destination folder isn't on
                    // screen, so "Moved to X" carries info the list doesn't.
                    is HomeEvent.ShowMoveSuccessSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.files_batch_move_success,
                                    event.folderName,
                                ),
                                kind = FoldioSnackbarKind.MOVE,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is HomeEvent.ShowAvailableOfflineStartedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.snackbar_available_offline_started,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is HomeEvent.ShowDownloadFailedSnackbar -> {
                        // W5' preview pivot — mirrors the
                        // `external_download_failed` snackbar from
                        // FileVersionsViewModel for the SAF Download path.
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.external_download_failed,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.ERROR,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is HomeEvent.ShowError -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = FoldioSnackbarKind.ERROR,
                                duration = SnackbarDuration.Long,
                            ),
                            null,
                        )
                    }
                    is HomeEvent.NavigateToVersions -> {
                        navController.navigate(
                            FileVersionsRoute(
                                fileId = event.itemId,
                                fileName = event.itemName,
                            ),
                        )
                    }
                }
            }

            HomeScreen(
                state = state,
                onAction = viewModel::onAction,
                snackbarHostState = snackbarHostState,
            )

            // Inline Move picker (parity with Files). Hosted here, not in
            // HomeScreen, because the picker's VM is Koin-scoped — HomeScreen
            // stays stateless/previewable. The picker VM performs the move and
            // emits MoveSucceeded; we map that to OnMovePickerResult so the VM
            // dismisses + refreshes.
            val moveTarget = state.selectedItemForActions
            if (moveTarget != null && state.showMovePicker) {
                ItemMovePickerHost(
                    itemId = moveTarget.id,
                    onMoved = { folderName ->
                        viewModel.onAction(
                            HomeAction.OnMovePickerResult(moved = true, folderName = folderName),
                        )
                    },
                    onDismiss = { viewModel.onAction(HomeAction.OnMovePickerResult(moved = false)) },
                )
            }
        }

        composable<FileBrowserRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<FileBrowserRoute>()
            val viewModel = koinViewModel<FileBrowserViewModel>()
            // Subscribing to `state` here triggers the VM's `.onStart {}` chain
            // (network gate, sync status, storage usage) on first collection.
            val state by viewModel.state.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            val showSnackbar = rememberSnackbarDispatch(snackbarHostState)

            // AC-002-057 / AC-002-063: deep-link into a folder when arriving
            // from a Search result or a Recents entry. Keyed on the id so a
            // later recomposition of the same entry with the same argument
            // won't re-dispatch.
            LaunchedEffect(route.openParentId) {
                route.openParentId?.let {
                    viewModel.onAction(FileBrowserAction.OpenFolder(it))
                }
            }

            // UPG-014: Move picker is now an in-screen dialog (hosted from
            // FileBrowserScreen). The savedStateHandle round-trip
            // ("moveDidSucceed" / "batchMoveTargetParentId") is gone — the
            // dialog reaches the host via FileBrowserAction directly, so
            // there is nothing for the NavGraph to bridge.

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is FileBrowserEvent.NavigateToFileDetail -> {
                        // File detail screen is a future wave
                    }
                    is FileBrowserEvent.NavigateToVersions -> {
                        navController.navigate(
                            FileVersionsRoute(
                                fileId = event.itemId,
                                fileName = event.itemName,
                            ),
                        )
                    }
                    is FileBrowserEvent.NavigateToSearch -> {
                        navController.navigate(
                            SearchRoute(
                                currentFolderId = event.currentFolderId,
                                currentFolderName = event.currentFolderName,
                            )
                        )
                    }
                    is FileBrowserEvent.ShowError -> {
                        // Errors display for 10 s (Long) so the user can read
                        // recovery details. ERROR kind (red glyph) per Figma;
                        // latest-wins so a burst can't serialize over the FAB.
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = FoldioSnackbarKind.ERROR,
                                duration = SnackbarDuration.Long,
                            ),
                            null,
                        )
                    }
                    // Batch delete: in-flight INFO only. There is no success
                    // snackbar (policy) — the list emptying via SSE ITEM_DELETED
                    // is the success signal.
                    is FileBrowserEvent.ShowDeleteInflightSnackbar -> {
                        val resId = if (event.count == 1) {
                            Res.string.files_batch_delete_inflight_singular
                        } else {
                            Res.string.files_batch_delete_inflight_plural
                        }
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = if (event.count == 1) {
                                    getString(resId)
                                } else {
                                    getString(resId, event.count)
                                },
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is FileBrowserEvent.ShowDeleteErrorSnackbar -> {
                        val resId = if (event.failedCount == 1) {
                            Res.string.files_batch_delete_error_singular
                        } else {
                            Res.string.files_batch_delete_error_plural
                        }
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(resId, event.failedCount),
                                kind = FoldioSnackbarKind.ERROR,
                                actionLabel = getString(Res.string.files_batch_retry),
                                withDismissAction = true,
                                duration = SnackbarDuration.Long,
                            ),
                        ) { result ->
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.onAction(
                                    FileBrowserAction.RetryBatchDelete(event.retryIds),
                                )
                            } else {
                                viewModel.onAction(FileBrowserAction.DismissErrorSnackbar)
                            }
                        }
                    }
                    // The one kept "success": the destination folder isn't on
                    // screen, so "Moved to X" carries info the list doesn't.
                    is FileBrowserEvent.ShowMoveSuccessSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.files_batch_move_success,
                                    event.folderName,
                                ),
                                kind = FoldioSnackbarKind.MOVE,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is FileBrowserEvent.ShowMoveInflightSnackbar -> {
                        val resId = if (event.count == 1) {
                            Res.string.files_batch_move_inflight_singular
                        } else {
                            Res.string.files_batch_move_inflight_plural
                        }
                        val targetName = event.targetFolderName.asStringAsync()
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = if (event.count == 1) {
                                    getString(resId, targetName)
                                } else {
                                    getString(resId, event.count, targetName)
                                },
                                kind = FoldioSnackbarKind.MOVE,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is FileBrowserEvent.ShowMoveErrorSnackbar -> {
                        val resId = if (event.failedCount == 1) {
                            Res.string.files_batch_move_error_singular
                        } else {
                            Res.string.files_batch_move_error_plural
                        }
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(resId, event.failedCount),
                                kind = FoldioSnackbarKind.ERROR,
                                actionLabel = getString(Res.string.files_batch_retry),
                                withDismissAction = true,
                                duration = SnackbarDuration.Long,
                            ),
                        ) { result ->
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.onAction(
                                    FileBrowserAction.RetryBatchMove(
                                        itemIds = event.retryIds,
                                        targetParentId = event.targetParentId,
                                    ),
                                )
                            } else {
                                viewModel.onAction(FileBrowserAction.DismissErrorSnackbar)
                            }
                        }
                    }
                    // Issue #194 polish-5 — generic in-flight "Copying…" fired
                    // when the user taps Paste here. For a file (200 sync) the
                    // copied row then appears on its own (no success snackbar);
                    // for a folder (202 async) the Sync feed surfaces progress.
                    FileBrowserEvent.ShowCopyInflightSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(Res.string.file_paste_inflight_snackbar),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    // Issue #194 polish-1: stage-time Info snackbar fired the
                    // moment the user taps Copy on a Files row.
                    is FileBrowserEvent.ShowClipboardStagedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.file_copy_staged_snackbar,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    // Available-offline pin queued (parity with Home/Recents).
                    is FileBrowserEvent.ShowAvailableOfflineStartedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.snackbar_available_offline_started,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    // #298: the export now runs in a background Worker — the tap
                    // ack is an immediate "queued" INFO snackbar; the completion
                    // notification owns the "Saved to Downloads" message.
                    is FileBrowserEvent.ShowDownloadSavedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.external_download_queued,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                }
            }

            // R5.2d: file-picker launcher for the upload FAB. Always
            // multi-file per design cache §1 "FAB Decision" — a single-file
            // selection lands as `PickResult.PickedBatch(listOf(file))` and
            // the VM degenerates it to the R5.2a snackbar path
            // (AC-R5-2d-045). Registered here (next to the VM) because
            // `rememberMultiFilePickerLauncher` hooks into the activity-
            // result / view-controller lifecycle — composition-scoped state
            // owned by the route entry, not the (stateless)
            // FileBrowserScreen.
            // Issue #260: the chooser-in-flight flag that suppresses auto-lock
            // for this app-initiated picker round-trip is owned by
            // FileBrowserViewModel — raised on OnFabClick, lowered in
            // onPickerResult — so the lifecycle coupling lives in the VM, not
            // this composable.
            val pickerLauncher = rememberMultiFilePickerLauncher { result ->
                viewModel.onAction(FileBrowserAction.PickerResult(result))
            }

            // R5.2c: POST_NOTIFICATIONS requester. Fired at the FAB-tap
            // boundary so users who skipped the post-login rationale screen
            // still get a chance to opt in before the first upload. Denial
            // does NOT block the upload — UploadWorker.trySetForeground
            // silently degrades per ERR-007.
            val postNotificationsPermissionRequester =
                rememberPostNotificationsPermissionRequester()

            // #298 — the Files-Downloads export posts a completion notification,
            // but the only opt-in point used to be the upload FAB. A user who
            // only ever downloads never got asked, so the notification was
            // silently suppressed (iOS authorization not-determined / Android 13+
            // POST_NOTIFICATIONS not-granted). Request once when the browser
            // appears too. Idempotent + cross-platform (expect/actual): no-op if
            // already determined, so it never re-prompts.
            LaunchedEffect(Unit) { postNotificationsPermissionRequester.requestIfNeeded() }

            // R5.2a: upload-flow one-time events. The VM emits OpenUploadPicker
            // when the user taps the FAB; we launch the OS picker here so the
            // platform actuals stay inside the launcher composable scope. The
            // remaining events drive `FoldioSnackbar` via custom `SnackbarVisuals`
            // (see `FoldioScaffold(snackbarContent = ...)` in `FileBrowserScreen`).
            ObserveAsEvents(viewModel.uploadEvents) { event ->
                when (event) {
                    FileBrowserUploadEvent.OpenUploadPicker -> {
                        // Fire-and-forget: the dialog is async, the picker
                        // opens immediately. If the user grants while the
                        // picker is open the next upload will get the
                        // notification; the current upload may run silently
                        // — that's acceptable degraded UX.
                        postNotificationsPermissionRequester.requestIfNeeded()
                        pickerLauncher.launch()
                    }
                    is FileBrowserUploadEvent.UploadStarted -> {
                        // Single-file uploads only (batch progress is owned by
                        // the global ops pill). The transient "Uploading…" cue
                        // is the user's only signal that work started; there is
                        // no success snackbar — the row appears on completion.
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.snackbar_upload_started_template,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is FileBrowserUploadEvent.UploadFailed -> {
                        val body = getString(
                            Res.string.snackbar_upload_failed_template,
                            event.reason.asStringAsync(),
                        )
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = body,
                                kind = FoldioSnackbarKind.ERROR,
                                actionLabel = getString(Res.string.action_retry),
                                duration = SnackbarDuration.Long,
                            ),
                        ) { result ->
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.onAction(FileBrowserAction.RetryUpload)
                            }
                        }
                    }
                }
            }

            // UPG-011 E-flow-3: adaptive container branches on
            // currentDeviceConfiguration() and renders the two-pane layout
            // (rail + content) on tablet/desktop, single-pane elsewhere.
            FileBrowserAdaptiveContainer(
                state = state,
                pagedItems = viewModel.pagedItems,
                refreshSignal = viewModel.refreshSignal,
                onAction = viewModel::onAction,
                snackbarHostState = snackbarHostState,
            )

            // UPG-014: Move picker dialogs. Each host owns a Koin-scoped
            // picker VM keyed on the picker payload (item id / item ids).
            // Hosted at the NavGraph composable layer so FileBrowserScreen
            // stays stateless and previewable — Koin context is only
            // required where the picker is actually rendered.
            state.showMovePickerFor?.let { item ->
                MovePickerDialogHost(
                    itemId = item.id,
                    onAction = viewModel::onAction,
                )
            }
            state.showBatchMovePickerForIds?.let { ids ->
                BatchMovePickerDialogHost(
                    itemIds = ids,
                    onAction = viewModel::onAction,
                )
            }
            // #299: the quota-recovery overlay is now mounted globally in
            // App.kt (GlobalQuotaRecoveryHost) so it surfaces from any screen —
            // no longer rendered here.

            // R5.2d batch-upload sheet moved to a global mount in `App.kt`
            // via `GlobalBatchUploadSheetHost` so the user can see batch
            // progress from any bottom-nav screen, not just Files. The
            // `BatchUploadAggregator` is a Koin `single` so its state
            // survives navigation across the bottom-nav graph.
        }

        composable<RecentsRoute> {
            val viewModel = koinViewModel<RecentsViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()

            // Issue #182 — per-row action-sheet outcomes surface as snackbars
            // (mirrors the Home wiring).
            val snackbarHostState = remember { SnackbarHostState() }
            val showSnackbar = rememberSnackbarDispatch(snackbarHostState)

            LaunchedEffect(Unit) { viewModel.onStart() }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is RecentsEvent.NavigateToItem -> {
                        // AC-002-063: open the item's parent folder so the user
                        // can see the item in context, not just land at root.
                        // Cross-tab jump into the Files tab (see NavigateToFile)
                        // — use tab-switch nav options so the bottom bar selects
                        // Files and stays re-selectable; restoreState=false lets
                        // the new openParentId be consumed instead of restoring
                        // the saved Files location.
                        navController.navigate(
                            FileBrowserRoute(openParentId = event.parentId)
                        ) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = false
                        }
                    }
                    // Issue #182 — per-row action snackbars (same shapes as Home).
                    // Errors + essential info only (delete success dropped — the
                    // row disappears on its own). Latest-wins dispatch.
                    // Issue #194 polish-1: stage-time Info snackbar.
                    is RecentsEvent.ShowClipboardStagedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.file_copy_staged_snackbar,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    // The one kept "success" — destination folder isn't on screen.
                    is RecentsEvent.ShowMoveSuccessSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.files_batch_move_success,
                                    event.folderName,
                                ),
                                kind = FoldioSnackbarKind.MOVE,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is RecentsEvent.ShowAvailableOfflineStartedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.snackbar_available_offline_started,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.INFO,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is RecentsEvent.ShowDownloadFailedSnackbar -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = getString(
                                    Res.string.external_download_failed,
                                    event.displayName,
                                ),
                                kind = FoldioSnackbarKind.ERROR,
                                duration = SnackbarDuration.Short,
                            ),
                            null,
                        )
                    }
                    is RecentsEvent.ShowError -> {
                        showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = FoldioSnackbarKind.ERROR,
                                duration = SnackbarDuration.Long,
                            ),
                            null,
                        )
                    }
                    is RecentsEvent.NavigateToVersions -> {
                        navController.navigate(
                            FileVersionsRoute(
                                fileId = event.itemId,
                                fileName = event.itemName,
                            ),
                        )
                    }
                }
            }

            RecentsScreen(
                state = state,
                pagedItems = viewModel.pagedItems,
                refreshSignal = viewModel.refreshSignal,
                onAction = viewModel::onAction,
                snackbarHostState = snackbarHostState,
            )

            // Inline Move picker (parity with Files) — hosted here for Koin
            // scope, like Home. The picker VM performs the move + emits
            // MoveSucceeded; mapped to OnMovePickerResult.
            val recentsMoveTarget = state.selectedItemForActions
            if (recentsMoveTarget != null && state.showMovePicker) {
                ItemMovePickerHost(
                    itemId = recentsMoveTarget.id,
                    onMoved = { folderName ->
                        viewModel.onAction(
                            RecentsAction.OnMovePickerResult(moved = true, folderName = folderName),
                        )
                    },
                    onDismiss = { viewModel.onAction(RecentsAction.OnMovePickerResult(moved = false)) },
                )
            }
        }

        composable<SettingsRoute> {
            val viewModel = koinViewModel<SettingsViewModel>()
            // Subscribing here triggers the VM's `_state.onStart {}` bootstrap
            // (account / storage / cache / preferences) on first collection.
            val state by viewModel.state.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            // Biometric enrol/disable needs the platform prompt + the master key
            // in memory — both owned outside the VM. The enable path reuses the
            // existing root BiometricEnrolmentSignal (reads the vault → enrols
            // BIOMETRIC under the OS prompt), the disable path re-enrols
            // DEVICE_CREDENTIAL so cold start still auto-unlocks silently.
            val biometricEnrolmentSignal = koinInject<BiometricEnrolmentSignal>()
            val masterKeyVault = koinInject<MasterKeyVault>()
            val masterKeyStore = koinInject<MasterKeyStore>()
            val biometricScope = rememberCoroutineScope()

            // ARCH-001: the ENABLE arm must NOT refresh synchronously after
            // requestOffer() — that only flips `pending = true`; the root dialog
            // hasn't shown, let alone been accepted, so a synchronous read would
            // see the OLD enrolment and snap the toggle back to OFF. Instead we
            // watch `pending` flip back to `false` (the user accepted/cancelled
            // the root BiometricEnrolmentDialog, which awaits enroll() before
            // clearing the signal) and refresh THEN, so the toggle settles on the
            // true persisted kind. The initial `false` on screen entry also
            // refreshes — harmless and equivalent to the VM's own onStart read.
            val biometricPending by biometricEnrolmentSignal.pending
                .collectAsStateWithLifecycle()
            LaunchedEffect(biometricPending) {
                if (!biometricPending) viewModel.refreshBiometricState()
            }

            // Storage figures (device breakdown + "Foldio cache" size) are
            // snapshots with no filesystem watcher, so they go stale after the
            // user opens/edits a file (which grows the warm cache) and returns.
            // Re-measure on every resume so the bar + Clear-cache row are live.
            LifecycleResumeEffect(Unit) {
                viewModel.refresh()
                onPauseOrDispose { }
            }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    SettingsEvent.NavigateToChangePassword ->
                        navController.navigate(PasswordChangeRoute)
                    SettingsEvent.NavigateToOfflineFiles ->
                        navController.navigate(OfflineFilesRoute)
                    SettingsEvent.SignedOut -> {
                        // The root session gate observes the cleared session and
                        // routes back to Login; nothing to do here.
                    }
                    SettingsEvent.RequestBiometricEnrolment -> {
                        // Fire the root enrolment offer. The toggle is refreshed by
                        // the LaunchedEffect above once `pending` clears — NOT here
                        // (ARCH-001), because the enroll happens asynchronously
                        // inside the root dialog's confirm().
                        biometricEnrolmentSignal.requestOffer()
                    }
                    SettingsEvent.RequestBiometricDisable -> {
                        biometricScope.launch {
                            val key = masterKeyVault.get()
                            if (key != null) {
                                // Re-enrol silently so cold-start remember-me survives.
                                masterKeyStore.enroll(key, EnrolmentKind.DEVICE_CREDENTIAL)
                            } else {
                                // Empty vault is an unlikely mid-session edge (the
                                // gate routes to Login first if the session is gone).
                                // We do NOT re-enrol — the old EnrolmentKind.BIOMETRIC
                                // stays — so refreshBiometricState() will snap the
                                // toggle back to ON. Surface that as an error so the
                                // user can actually diagnose it (Phase 6c review
                                // finding on PR #125 — HomeNavGraph.kt:505). Without
                                // this signal, the unexplained snap-back is
                                // indistinguishable from a UI bug.
                                viewModel.notifyBiometricDisableFailed()
                            }
                            viewModel.refreshBiometricState()
                        }
                    }
                    is SettingsEvent.ShowError -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = FoldioSnackbarKind.ERROR,
                            ),
                        )
                    }
                }
            }

            SettingsScreen(
                state = state,
                onAction = viewModel::onAction,
                snackbarHostState = snackbarHostState,
            )
        }

        // W5b / ADR-018: Offline / downloaded files list, pushed from Settings →
        // "Manage offline files" (Figma 1650:10319). Lists COMPLETED downloads
        // with a per-row evict affordance; back-nav pops to Settings.
        composable<OfflineFilesRoute> {
            val viewModel = koinViewModel<OfflineFilesViewModel>()
            // Observation bootstraps on first collection via the VM's
            // `.onStart {}` operator — no imperative onStart() call.
            val state by viewModel.state.collectAsStateWithLifecycle()
            // Phase 6c (PR #126-4): own snackbar host so feed-failure events
            // can be surfaced via the screen's FoldioScaffold instead of
            // silently sitting on the loading skeleton forever.
            val offlineSnackbarHostState = remember { SnackbarHostState() }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    OfflineFilesEvent.NavigateBack -> navController.popBackStack()
                    is OfflineFilesEvent.ShowError -> {
                        offlineSnackbarHostState.currentSnackbarData?.dismiss()
                        offlineSnackbarHostState.showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = FoldioSnackbarKind.ERROR,
                            ),
                        )
                    }
                }
            }

            OfflineFilesScreen(
                state = state,
                onAction = viewModel::onAction,
                snackbarHostState = offlineSnackbarHostState,
            )
        }

        // W5a-1 — Sync tab shell: status header + connectivity banners +
        // scope chips + empty states. The VM is a pure consumer of
        // SyncRepository.status; it does not own the SSE lifecycle. Active
        // transfers / failed lists / conflict resolution land in W5a-2/3/4.
        composable<SyncRoute> {
            val viewModel = koinViewModel<SyncViewModel>()
            // Status + Wi-Fi-only observation bootstraps on first collection of
            // `state` via the VM's `.onStart {}` operator; WhileSubscribed
            // handles teardown/re-subscribe — no imperative onStart() call.
            val state by viewModel.state.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            // W5' relay (see ConflictSnackbarRelay KDoc) — drains
            // resolution-outcome snackbars produced by the modal dialog into
            // the Sync tab's own SnackbarHost.
            val conflictResolutionRelay =
                koinInject<com.plcoding.foldio.conflicts.presentation.ConflictSnackbarRelay>()
            ObserveAsEvents(conflictResolutionRelay.events) { event ->
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    FoldioSnackbarVisuals(
                        message = event.message.asStringAsync(),
                        kind = event.kind,
                    ),
                )
            }

            // W5a-3 (WARN-2): surface retry-enqueue failures as an error snackbar.
            // W5'  (AC-W5p-B-001): conflict-row taps surface the W5' modal dialog.
            // W5'  (AC-W5p-B-048): foreground SSE conflict-detected → WARNING
            // snackbar with a "Resolve" action that opens the same modal dialog.
            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is SyncEvent.ShowError -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = FoldioSnackbarKind.ERROR,
                            ),
                        )
                    }
                    is SyncEvent.OpenConflictResolution -> {
                        // launchSingleTop so a fast double-tap on the conflict row
                        // doesn't stack two identical dialogs (the second would then
                        // resolve an already-resolved conflict).
                        navController.navigate(ConflictResolutionRoute(fileId = event.fileId)) {
                            launchSingleTop = true
                        }
                    }
                    is SyncEvent.ShowConflictDetectedSnackbar -> {
                        // Choose parameterised or generic copy depending on whether
                        // the file name resolved by emit time (file_name_cache hit).
                        val message = if (event.displayName.isNotBlank()) {
                            getString(
                                Res.string.conflict_detected_foreground_snackbar,
                                event.displayName,
                            )
                        } else {
                            getString(
                                Res.string.conflict_detected_foreground_snackbar_generic,
                            )
                        }
                        val resolveLabel = getString(Res.string.conflict_resolve_action)
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            FoldioSnackbarVisuals(
                                message = message,
                                kind = FoldioSnackbarKind.WARNING,
                                actionLabel = resolveLabel,
                            ),
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            navController.navigate(
                                ConflictResolutionRoute(fileId = event.fileId),
                            ) {
                                launchSingleTop = true
                            }
                        }
                    }
                }
            }

            SyncScreen(
                state = state,
                onAction = viewModel::onAction,
                snackbarHostState = snackbarHostState,
            )
        }

        // W5' conflict-resolution modal dialog. Modal route overlaid on top of
        // the Sync tab — the dialog VM is scoped to this back-stack entry and
        // re-created when a different fileId opens the dialog.
        //
        // Snackbar routing: the dialog has no SnackbarHost of its own. On a
        // resolution outcome (success or error) the dialog host calls
        // [com.plcoding.foldio.conflicts.presentation.ConflictResolutionEvent]
        // callbacks; we re-route them through the global resolutionSnackbarRelay
        // (a process-singleton Channel injected via Koin) which the SyncRoute
        // collects into its existing snackbarHostState. Keeping the relay
        // app-global avoids the back-stack-entry SavedStateHandle dance (and
        // its UiText.Parcelable hurdle) and keeps the snackbar attached to the
        // Sync tab where the user's attention is.
        // REV-001 (P0 fix): the nav-level DialogProperties govern Compose
        // Navigation's DialogNavigator back-press / scrim-tap handler, which
        // runs BEFORE the inner BasicAlertDialog's reactive `isLoading` guard.
        // Hard-coding both flags to `true` here used to bypass the inner
        // guard and let users dismiss the dialog mid-API-call via system back
        // (orphaning the in-flight resolution coroutine). Both flags are now
        // `false` at the nav level so dismissal is owned entirely by the
        // inner dialog — which already drives DialogProperties reactively from
        // state.isLoading and only invokes onDismissRequest when safe.
        dialog<ConflictResolutionRoute>(
            dialogProperties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) { backStackEntry ->
            val route = backStackEntry.toRoute<ConflictResolutionRoute>()
            val vm = koinViewModel<com.plcoding.foldio.conflicts.presentation.ConflictResolutionViewModel>(
                parameters = { parametersOf(route.fileId) },
            )
            val relay = koinInject<com.plcoding.foldio.conflicts.presentation.ConflictSnackbarRelay>()
            com.plcoding.foldio.conflicts.presentation.ConflictResolutionScreen(
                viewModel = vm,
                onDismiss = { navController.popBackStack() },
                onShowSnackbar = { message, kind ->
                    relay.send(message, kind)
                },
            )
        }

        // FIX-LOOP-5 — "Stay in the loop" rationale screen (Figma 1:1387).
        // Inside HomeGraph so it sits on top of the bottom-bar shell after
        // login. The screen is a one-shot that marks itself seen on either
        // CTA and routes back via NavigateBack.
        composable<NotificationsRationaleRoute> {
            val viewModel = koinViewModel<com.plcoding.foldio.auth.presentation.notifications.NotificationsRationaleViewModel>()
            com.plcoding.foldio.auth.presentation.notifications.NotificationsRationaleScreenRoot(
                viewModel = viewModel,
                onDismissed = { navController.popBackStack() },
            )
        }

        composable<SearchRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<SearchRoute>()
            // AC-W6-030: plumb the launching folder id + name into the VM so
            // it can pick the default scope (Current vs Everywhere), forward
            // the id as `parentId` when scope=Current, and label the Current
            // chip with the folder name. Null id = Search opened from Home /
            // root, in which case the chip is hidden anyway.
            val viewModel = koinViewModel<SearchViewModel>(
                parameters = {
                    parametersOf(route.currentFolderId, route.currentFolderName)
                },
            )
            val state by viewModel.state.collectAsStateWithLifecycle()

            // Connectivity-observer subscription (and any other one-shot
            // bootstrap) lives in vm.onStart() — idempotent, guarded by an
            // internal `started` flag.
            LaunchedEffect(Unit) { viewModel.onStart() }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is SearchEvent.NavigateToItem -> {
                        // AC-002-057: open the result's parent folder. Search can
                        // be launched from Home (no FileBrowser on the stack) or
                        // from Files, so land in the Files tab via the same
                        // tab-switch nav options as NavigateToFile (avoids the
                        // nested-FileBrowser stuck-tab bug); restoreState=false so
                        // the openParentId is consumed by the arrival
                        // LaunchedEffect(route.openParentId).
                        navController.navigate(
                            FileBrowserRoute(openParentId = event.parentId)
                        ) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = false
                        }
                    }
                    SearchEvent.NavigateBack -> {
                        navController.popBackStack()
                    }
                }
            }

            SearchScreen(
                state = state,
                pagedResults = viewModel.pagedResults,
                onAction = viewModel::onAction,
                resolveParentPath = viewModel::resolveParentPath,
            )
        }

        // UPG-014: MovePickerRoute + BatchMovePickerRoute composable
        // destinations removed. The Move picker is now a dialog hosted from
        // FileBrowserScreen.

        // Per-file Version History screen (AC-005). The route carries
        // (fileId, fileName); the VM receives them as primitives via
        // `parametersOf(...)` per `feedback_presentation_patterns`.
        //
        // W5' preview pivot — past-version View + Download delegate to the
        // platform handler via `ExternalEditor.view/download` inside the VM;
        // no `onOpenPreview` callback is wired any more (closes #165, #172).
        composable<FileVersionsRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<FileVersionsRoute>()
            val viewModel = koinViewModel<FileVersionsViewModel>(
                parameters = { parametersOf(route.fileId, route.fileName) },
            )
            FileVersionsScreenRoot(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
