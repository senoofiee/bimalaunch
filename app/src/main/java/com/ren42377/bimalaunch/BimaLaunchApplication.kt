package com.ren42377.bimalaunch

import android.app.Application
import com.ren42377.bimalaunch.data.local.DataStoreStorage
import com.ren42377.bimalaunch.data.repository.PortalRepository
import com.ren42377.bimalaunch.data.repository.SettingsRepository

/**
 * Lightweight manual dependency container for application-scoped repositories.
 */
class AppContainer(application: Application) {
    private val storage = DataStoreStorage(application)
    val portalRepository: PortalRepository = storage
    val settingsRepository: SettingsRepository = storage
}

/**
 * Custom Application class hosting [AppContainer].
 */
class BimaLaunchApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
