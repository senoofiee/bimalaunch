package com.ren42377.bimalaunch.data.repository

import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.AppSettings
import com.ren42377.bimalaunch.data.model.AppThemeMode
import com.ren42377.bimalaunch.data.model.SchoolPortal
import kotlinx.coroutines.flow.Flow

/**
 * Contract for managing user-added school exam portals.
 */
interface PortalRepository {
    val portals: Flow<List<SchoolPortal>>

    suspend fun addPortal(
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ): SchoolPortal

    suspend fun updatePortal(portal: SchoolPortal)

    suspend fun deletePortal(portalId: String)

    suspend fun importPortals(portals: List<SchoolPortal>): Int
}

/**
 * Contract for managing persisted application preferences.
 */
interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun setOnboardingCompleted(completed: Boolean)

    suspend fun setThemeMode(mode: AppThemeMode)

    suspend fun setLanguage(language: AppLanguage)

    suspend fun setSelectedPortalId(portalId: String?)

    suspend fun setSafeMode(enabled: Boolean)
}
