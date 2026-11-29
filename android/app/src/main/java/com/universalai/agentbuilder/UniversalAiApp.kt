package com.universalai.agentbuilder

import android.app.Application
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import com.universalai.agentbuilder.di.appModules

class UniversalAiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@UniversalAiApp)
            modules(appModules)
        }
    }
}
