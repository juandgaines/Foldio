package com.plcoding.foldio.filemanagement.di

import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.filemanagement.data.FileRepositoryImpl
import com.plcoding.foldio.filemanagement.data.FilesApiService
import com.plcoding.foldio.filemanagement.data.StorageApiService
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsViewModel
import com.plcoding.foldio.filemanagement.presentation.search.SearchViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val fileManagementModule = module {
    singleOf(::FilesApiService)
    singleOf(::StorageApiService)
    singleOf(::FileRepositoryImpl) bind FileRepository::class
    single { get<FoldioDatabase>().itemDao() }
    // NB: remoteKeysDao is registered in coreModule (it's a core-level DAO used
    // by Paging infrastructure). Do NOT re-register here — Koin with duplicate
    // definition checking would throw at startup (flagged in PR #12 review).

    viewModelOf(::FileBrowserViewModel)
    viewModel { params -> MovePickerViewModel(itemId = params.get(), fileRepository = get()) }
    // UPG-013-015: batch picker takes a typed `List<String>` from the
    // nav route. Koin's `parametersOf(route.itemIds)` injects it here.
    viewModel { params ->
        BatchMovePickerViewModel(itemIds = params.get(), fileRepository = get())
    }
    viewModelOf(::SearchViewModel)
    viewModelOf(::RecentsViewModel)
}
