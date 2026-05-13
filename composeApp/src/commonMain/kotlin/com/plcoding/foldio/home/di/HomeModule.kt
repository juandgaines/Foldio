package com.plcoding.foldio.home.di

import com.plcoding.foldio.home.data.HomeRepositoryImpl
import com.plcoding.foldio.home.domain.HomeRepository
import com.plcoding.foldio.home.presentation.HomeViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val homeModule = module {
    singleOf(::HomeRepositoryImpl) bind HomeRepository::class
    viewModelOf(::HomeViewModel)
}
