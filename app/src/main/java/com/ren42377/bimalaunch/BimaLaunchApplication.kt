package com.ren42377.bimalaunch

import android.app.Application
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.data.local.DataStoreStorage
import com.ren42377.bimalaunch.data.repository.PortalRepository
import com.ren42377.bimalaunch.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Lightweight manual dependency container for application-scoped repositories and AI chat state.
 */
class AppContainer(application: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val storage = DataStoreStorage(application)
    val portalRepository: PortalRepository = storage
    val settingsRepository: SettingsRepository = storage
    val chatController: ChatController by lazy { ChatController(application, appScope) }
    val autoController: AutoController by lazy { AutoController(application, chatController, appScope) }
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
