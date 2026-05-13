package com.plcoding.foldio.conflicts.di

import com.plcoding.foldio.conflicts.data.ConflictRepositoryImpl
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.database.FoldioDatabase
import org.koin.dsl.module

val conflictsModule = module {
    single { get<FoldioDatabase>().conflictDao() }
    single<ConflictRepository> { ConflictRepositoryImpl(dao = get()) }
}
