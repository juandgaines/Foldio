package com.plcoding.foldio.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserAction
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserEvent
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserScreen
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerEvent
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerScreen
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsEvent
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsScreen
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsViewModel
import com.plcoding.foldio.filemanagement.presentation.search.SearchEvent
import com.plcoding.foldio.filemanagement.presentation.search.SearchScreen
import com.plcoding.foldio.filemanagement.presentation.search.SearchViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

fun NavGraphBuilder.homeNavGraph(navController: NavController) {
    navigation<HomeGraph>(startDestination = FileBrowserRoute) {
        composable<FileBrowserRoute> {
            val viewModel = koinViewModel<FileBrowserViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(Unit) { viewModel.onStart() }

            // Read move result from MovePicker when returning. This is a side
            // effect (reads + mutates savedStateHandle, dispatches a VM action)
            // that must run exactly once per return — wrap in LaunchedEffect
            // keyed to the handle instead of firing it during composition,
            // which could re-fire on recomposition (PR #13 review).
            val savedStateHandle = navController.currentBackStackEntry?.savedStateHandle
            LaunchedEffect(savedStateHandle) {
                val moveTargetParentId = savedStateHandle
                    ?.get<String>("moveTargetParentId")
                    ?: return@LaunchedEffect
                savedStateHandle.remove<String>("moveTargetParentId")
                viewModel.onAction(FileBrowserAction.MoveItem(moveTargetParentId))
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
                    is FileBrowserEvent.ShowError -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(event.message.asStringAsync())
                    }
                }
            }

            FileBrowserScreen(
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
                        // Navigate to file browser (future: pass parentId to navigate into folder)
                        navController.navigate(FileBrowserRoute) {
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

        composable<SearchRoute> {
            val viewModel = koinViewModel<SearchViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()

            ObserveAsEvents(viewModel.events) { event ->
                when (event) {
                    is SearchEvent.NavigateToItem -> {
                        // Navigate back to file browser (future: pass parentId to navigate into folder)
                        navController.popBackStack()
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
                    is MovePickerEvent.MoveConfirmed -> {
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set("moveTargetParentId", event.targetParentId)
                        navController.popBackStack()
                    }
                    MovePickerEvent.NavigateBack -> {
                        navController.popBackStack()
                    }
                    is MovePickerEvent.ShowError -> {
                        // Handled via snackbar in a future iteration
                    }
                }
            }

            MovePickerScreen(
                state = state,
                onAction = viewModel::onAction,
            )
        }
    }
}
