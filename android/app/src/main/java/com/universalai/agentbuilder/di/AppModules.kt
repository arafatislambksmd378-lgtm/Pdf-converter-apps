package com.universalai.agentbuilder.di

import androidx.room.Room
import com.google.gson.Gson
import com.universalai.agentbuilder.data.local.CacheDatabase
import com.universalai.agentbuilder.data.local.SessionStore
import com.universalai.agentbuilder.data.remote.ApiClient
import com.universalai.agentbuilder.data.remote.ApiService
import com.universalai.agentbuilder.data.repository.DashboardRepository
import com.universalai.agentbuilder.viewmodel.HomeViewModel
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

private val dataModule = module {
    single { Gson() }
    single { SessionStore(androidContext()) }
    single {
        Room.databaseBuilder(androidContext(), CacheDatabase::class.java, "universal_ai_cache.db")
            .fallbackToDestructiveMigration()
            .build()
    }
    single { get<CacheDatabase>().cacheDao() }
}

private val networkModule = module {
    single {
        // Session token lookup is blocking-by-design here; token is read once per interceptor call
        // on the network dispatcher, which is acceptable for a low-traffic mobile client.
        val store = get<SessionStore>()
        ApiClient.okHttp(sessionTokenProvider = { runBlocking { store.token() } })
    }
    single<ApiService> { ApiClient.service(get()) }
}

private val repositoryModule = module {
    single { DashboardRepository(api = get(), cacheDao = get(), gson = get()) }
}

private val viewModelModule = module {
    viewModel { HomeViewModel(dashboardRepository = get(), sessionStore = get()) }
}

val appModules = listOf(dataModule, networkModule, repositoryModule, viewModelModule)
