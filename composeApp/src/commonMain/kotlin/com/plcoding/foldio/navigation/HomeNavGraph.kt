package com.plcoding.foldio.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import androidx.compose.material3.SnackbarResult
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.files_batch_delete_error_plural
import foldio.composeapp.generated.resources.files_batch_delete_error_singular
import foldio.composeapp.generated.resources.files_batch_delete_success_plural
import foldio.composeapp.generated.resources.files_batch_delete_success_singular
import foldio.composeapp.generated.resources.files_batch_move_error_plural
import foldio.composeapp.generated.resources.files_batch_move_error_singular
import foldio.composeapp.generated.resources.files_batch_move_success
import foldio.composeapp.generated.resources.files_batch_retry
import org.jetbrains.compose.resources.getString
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserAction
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserEvent
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserAdaptiveContainer
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerEvent
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerScreen
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerEvent
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerScreen
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsEvent
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsScreen
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsViewModel
import com.plcoding.foldio.filemanagement.presentation.search.SearchEvent
import com.plcoding.foldio.filemanagement.presentation.search.SearchScreen
import com.plcoding.foldio.filemanagement.presentation.search.SearchViewModel
import com.plcoding.foldio.home.presentation.HomeEvent
import com.plcoding.foldio.home.presentation.HomeScreen
import com.plcoding.foldio.home.presentation.HomeViewModel
import com.plcoding.foldio.sync.presentation.SyncPlaceholderScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

fun NavGraphBuilder.homeNavGraph(navController: NavController) {
    navigation<HomeGraph>(startDestination = HomeRoute) {
        composable<HomeRoute> {
            val viewModel = koinViewModel<HomeViewModel>()
            // PR #63 fix-loop-2 — no manual onStart() trigger; the VM's
            // `_state.onStart {}.stateIn(...)` chain bootstraps load +
            // observers the first time the screen subscribes here.
            val state by viewModel.state.collectAsStateWithLifecycle()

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
                        navController.navigate(
                            FileBrowserRoute(openParentId = event.parentId)
                        ) {
                            popUpTo<FileBrowserRoute> { inclusive = true }
                        }
                    }
                    // PR #63 fix-loop-2 — account surface aliases to
                    // Settings until a dedicated Account screen ships.
                    HomeEvent.NavigateToAccount -> {
                        navController.navigate(SettingsRoute)
                    }
                    // PR #63 fix-loop-2 — offline files surface aliases
                    // to the file browser (which serves cached items
                    // when offline per AC-W45-home-047). A dedicated
                    // Offline tab is a follow-up.
                    HomeEvent.NavigateToOfflineFiles -> {
                        navController.navigate(FileBrowserRoute())
                    }
                }
            }

            HomeScreen(
                state = state,
                onAction = viewModel::onAction,
            )
        }

        composable<FileBrowserRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<FileBrowserRoute>()
            val viewModel = koinViewModel<FileBrowserViewModel>()
            // Subscribing to `state` here triggers the VM's `.onStart {}` chain
            // (network gate, sync status, storage usage) on first collection.
            val state by viewModel.state.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            // AC-002-057 / AC-002-063: deep-link into a folder when arriving
            // from a Search result or a Recents entry. Keyed on the id so a
            // later recomposition of the same entry with the same argument
            // won't re-dispatch.
            LaunchedEffect(route.openParentId) {
                route.openParentId?.let {
                    viewModel.onAction(FileBrowserAction.OpenFolder(it))
                }
            }

            // MovePicker now performs the move PATCH itself (AC-002-094) so
            // it can stay open on CIRCULAR_MOVE / VERSION_CONFLICT. It signals
            // success by setting `moveDidSucceed = true` on the FileBrowser
            // backstack entry's savedStateHandle; we consume it here to trigger
            // a Refresh (which re-pulls storage usage + RemoteMediator REFRESH).
            // Paging 3 already observes Room so the item list updates even
            // without this Refresh — this is only for the secondary state.
            val savedStateHandle = navController.currentBackStackEntry?.savedStateHandle
            // CRIT-001 (Phase 6b fix): two LaunchedEffect blocks consume distinct
            // savedStateHandle keys ("moveDidSucceed" for the single-item picker,
            // "batchMoveTargetParentId" for the batch picker). Compose identifies
            // effects by their key list — using identical keys collapses them into
            // one slot and only the *second* block runs, silently dropping the
            // first. Pass each block's signal-key as a distinct second key so
            // both effects get their own slot and both fire.
            LaunchedEffect(savedStateHandle, "moveDidSucceed") {
                val moveDidSucceed = savedStateHandle
                    ?.get<Boolean>("moveDidSucceed")
                    ?: return@LaunchedEffect
                savedStateHandle.remove<Boolean>("moveDidSucceed")
                if (moveDidSucceed) viewModel.onAction(FileBrowserAction.Refresh)
            }

            // UPG-013: batch-move picker confirm result. The picker writes
            // the target parent id here and pops back; we re-dispatch
            // `ConfirmBatchMove` so the existing FileBrowserVM.batchMove
            // path handles the API call + selection clear + retry-on-error
            // snackbar (UPG-010-031). This avoids duplicating the move RPC
            // surface inside the picker (R-013-006: ConfirmBatchMove path
            // unchanged).
            LaunchedEffect(savedStateHandle, "batchMoveTargetParentId") {
                val targetParentId = savedStateHandle
                    ?.get<String>("batchMoveTargetParentId")
                    ?: return@LaunchedEffect
                savedStateHandle.remove<String>("batchMoveTargetParentId")
                viewModel.onAction(
                    FileBrowserAction.ConfirmBatchMove(targetParentId = targetParentId),
                )
            }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is FileBrowserEvent.NavigateToFileDetail -> {
                        // File detail screen is a future wave
                    }
                    FileBrowserEvent.NavigateToSearch -> {
                        navController.navigate(SearchRoute)
                    }
                    is FileBrowserEvent.NavigateToMovePicker -> {
                        navController.navigate(MovePickerRoute(event.itemId))
                    }
                    is FileBrowserEvent.NavigateToBatchMovePicker -> {
                        // UPG-013-009: push the multi-item picker. Selection
                        // state is preserved on the FileBrowserVM so a
                        // picker-cancel returns to the same selection
                        // (R-013-003).
                        navController.navigate(BatchMovePickerRoute(itemIds = event.itemIds))
                    }
                    is FileBrowserEvent.ShowError -> {
                        // UPG-010-032: error snackbars (delete + move + open-folder
                        // failures + batch SSE failures) display for 10 s so the
                        // user has time to read recovery details. Material 3
                        // `SnackbarDuration.Long` is the 10 s preset; success
                        // snackbars keep the default Short (4 s) convention.
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            message = event.message.asStringAsync(),
                            duration = SnackbarDuration.Long,
                        )
                    }
                    // UPG-010 E-flow-1: batch-outcome snackbars. The screen-level
                    // SnackbarHost shows the string via Material3 default rendering
                    // today; a follow-up will route these through `FoldioSnackbar`
                    // Kind=Success/Error/Move once the host supports the custom
                    // snackbar slot. For now we surface localized copy so the
                    // user gets the correct outcome message and ACs UPG-010-015 /
                    // UPG-010-026 are observable in code.
                    is FileBrowserEvent.ShowDeleteSuccessSnackbar -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val resId = if (event.deletedCount == 1) {
                            Res.string.files_batch_delete_success_singular
                        } else {
                            Res.string.files_batch_delete_success_plural
                        }
                        snackbarHostState.showSnackbar(
                            getString(resId, event.deletedCount),
                        )
                    }
                    is FileBrowserEvent.ShowDeleteErrorSnackbar -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val resId = if (event.failedCount == 1) {
                            Res.string.files_batch_delete_error_singular
                        } else {
                            Res.string.files_batch_delete_error_plural
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = getString(resId, event.failedCount),
                            actionLabel = getString(Res.string.files_batch_retry),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onAction(
                                FileBrowserAction.RetryBatchDelete(event.retryIds),
                            )
                        } else {
                            viewModel.onAction(FileBrowserAction.DismissErrorSnackbar)
                        }
                    }
                    is FileBrowserEvent.ShowMoveSuccessSnackbar -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            getString(Res.string.files_batch_move_success, event.folderName),
                        )
                    }
                    is FileBrowserEvent.ShowMoveErrorSnackbar -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val resId = if (event.failedCount == 1) {
                            Res.string.files_batch_move_error_singular
                        } else {
                            Res.string.files_batch_move_error_plural
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = getString(resId, event.failedCount),
                            actionLabel = getString(Res.string.files_batch_retry),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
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
        }

        composable<RecentsRoute> {
            val viewModel = koinViewModel<RecentsViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) { viewModel.onStart() }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is RecentsEvent.NavigateToItem -> {
                        // AC-002-063: open the item's parent folder so the user
                        // can see the item in context, not just land at root.
                        // popUpTo replaces the existing FileBrowser entry so the
                        // new route args are actually consumed.
                        navController.navigate(
                            FileBrowserRoute(openParentId = event.parentId)
                        ) {
                            popUpTo<FileBrowserRoute> { inclusive = true }
                        }
                    }
                }
            }

            RecentsScreen(
                state = state,
                onAction = viewModel::onAction,
            )
        }

        composable<SettingsRoute> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("Settings")
            }
        }

        // PR #63 fix-loop-2 — Sync placeholder. Real Sync feature
        // (conflict queue, retry controls, peer-device list) is a
        // follow-up wave.
        composable<SyncRoute> {
            SyncPlaceholderScreen()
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

        composable<SearchRoute> {
            val viewModel = koinViewModel<SearchViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is SearchEvent.NavigateToItem -> {
                        // AC-002-057: open the result's parent folder. popUpTo
                        // with inclusive=true replaces the existing FileBrowser
                        // entry so its new openParentId arg is consumed by the
                        // LaunchedEffect(route.openParentId) on arrival.
                        navController.navigate(
                            FileBrowserRoute(openParentId = event.parentId)
                        ) {
                            popUpTo<FileBrowserRoute> { inclusive = true }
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
            )
        }

        composable<MovePickerRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<MovePickerRoute>()
            val viewModel = koinViewModel<MovePickerViewModel>(
                parameters = { parametersOf(route.itemId) }
            )
            val state by viewModel.state.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) { viewModel.onStart() }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    MovePickerEvent.MoveSucceeded -> {
                        // VM already performed the PATCH + Room upsert + remote_keys
                        // cleanup. Signal FileBrowser to refresh secondary state
                        // (storage usage, pager cursors) and pop back. The item
                        // list itself updates via Room observation regardless.
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set("moveDidSucceed", true)
                        navController.popBackStack()
                    }
                    MovePickerEvent.NavigateBack -> {
                        navController.popBackStack()
                    }
                    is MovePickerEvent.ShowError -> {
                        // Error is surfaced in-picker via state.error; the picker
                        // stays open so the user can pick another target (AC-002-094).
                    }
                }
            }

            MovePickerScreen(
                state = state,
                onAction = viewModel::onAction,
            )
        }

        // UPG-013-010: batch (multi-item) move picker destination. Pushed by
        // FileBrowser on `NavigateToBatchMovePicker`. The picker hosts a
        // folder-tree UI mirroring `MovePickerScreen` but does NOT perform
        // the move call itself — on confirm, it writes the target id to
        // FileBrowser's savedStateHandle and pops back, where the existing
        // `LaunchedEffect(savedStateHandle)` consumer re-dispatches
        // `ConfirmBatchMove` → FileBrowserVM.batchMove() (UPG-013-011).
        // Cancel pops back with no dispatch — selection state survives
        // (UPG-013-012 + R-013-003).
        composable<BatchMovePickerRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<BatchMovePickerRoute>()
            val viewModel = koinViewModel<BatchMovePickerViewModel>(
                parameters = { parametersOf(route.itemIds) }
            )
            val state by viewModel.state.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) { viewModel.onStart() }

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is BatchMovePickerEvent.MoveConfirmed -> {
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set("batchMoveTargetParentId", event.targetParentId)
                        navController.popBackStack()
                    }
                    BatchMovePickerEvent.NavigateBack -> {
                        navController.popBackStack()
                    }
                }
            }

            BatchMovePickerScreen(
                state = state,
                onAction = viewModel::onAction,
            )
        }
    }
}
