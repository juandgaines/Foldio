package com.plcoding.foldio.filemanagement.di

import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.filemanagement.data.FileRepositoryImpl
import com.plcoding.foldio.filemanagement.data.ItemsApiService
import com.plcoding.foldio.filemanagement.data.StorageApiService
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsViewModel
import com.plcoding.foldio.filemanagement.presentation.search.SearchViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val fileManagementModule = module {
    singleOf(::ItemsApiService)
    singleOf(::StorageApiService)
    singleOf(::FileRepositoryImpl) bind FileRepository::class
    single { get<FoldioDatabase>().itemDao() }
    single { get<FoldioDatabase>().remoteKeysDao() }

    viewModelOf(::FileBrowserViewModel)
    viewModel { params -> MovePickerViewModel(itemId = params.get(), fileRepository = get()) }
    viewModelOf(::SearchViewModel)
    viewModelOf(::RecentsViewModel)
}
