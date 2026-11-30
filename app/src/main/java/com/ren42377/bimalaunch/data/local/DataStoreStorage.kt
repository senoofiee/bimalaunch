package com.ren42377.bimalaunch.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.AppSettings
import com.ren42377.bimalaunch.data.model.AppThemeMode
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.data.repository.PortalRepository
import com.ren42377.bimalaunch.data.repository.SettingsRepository
import com.ren42377.bimalaunch.security.UrlSanitizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.bimaLaunchDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "bimalaunch_preferences"
)

/**
 * Jetpack DataStore backed implementation for [PortalRepository] and [SettingsRepository].
 */
class DataStoreStorage(context: Context) : PortalRepository, SettingsRepository {

    private val dataStore = context.applicationContext.bimaLaunchDataStore

    private object Keys {
        val PORTALS_JSON = stringPreferencesKey("portals_json")
        val SELECTED_PORTAL_ID = stringPreferencesKey("selected_portal_id")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val SAFE_MODE = booleanPreferencesKey("safe_mode")
    }

    override val portals: Flow<List<SchoolPortal>> = dataStore.data.map { prefs ->
        PortalJsonCodec.decode(prefs[Keys.PORTALS_JSON])
    }

    override val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        val rawThemeMode = prefs[Keys.THEME_MODE]
        val themeMode = when {
            rawThemeMode != null -> AppThemeMode.fromCode(rawThemeMode)
            prefs.contains(Keys.DARK_THEME) -> {
                if (prefs[Keys.DARK_THEME] == true) AppThemeMode.DARK else AppThemeMode.LIGHT
            }
            else -> AppThemeMode.SYSTEM
        }
        AppSettings(
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = themeMode,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            selectedPortalId = prefs[Keys.SELECTED_PORTAL_ID],
            safeMode = prefs[Keys.SAFE_MODE] ?: false
        )
    }

    override suspend fun addPortal(
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ): SchoolPortal {
        val portal = SchoolPortal(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            url = UrlSanitizer.normalizeBaseUrl(url),
            customUserAgent = customUserAgent.trim(),
            examKey = examKey.trim(),
            customAppSignature = customAppSignature.trim()
        )
        dataStore.edit { prefs ->
            val current = PortalJsonCodec.decode(prefs[Keys.PORTALS_JSON]).toMutableList()
            current.add(portal)
            prefs[Keys.PORTALS_JSON] = PortalJsonCodec.encode(current)
            prefs[Keys.SELECTED_PORTAL_ID] = portal.id
        }
        return portal
    }

    override suspend fun updatePortal(portal: SchoolPortal) {
        val sanitized = portal.copy(
            name = portal.name.trim(),
            url = UrlSanitizer.normalizeBaseUrl(portal.url),
            customUserAgent = portal.customUserAgent.trim(),
            examKey = portal.examKey.trim(),
            customAppSignature = portal.customAppSignature.trim()
        )
        dataStore.edit { prefs ->
            val current = PortalJsonCodec.decode(prefs[Keys.PORTALS_JSON]).map { existing ->
                if (existing.id == sanitized.id) sanitized else existing
            }
            prefs[Keys.PORTALS_JSON] = PortalJsonCodec.encode(current)
        }
    }

    override suspend fun deletePortal(portalId: String) {
        dataStore.edit { prefs ->
            val current = PortalJsonCodec.decode(prefs[Keys.PORTALS_JSON])
                .filterNot { it.id == portalId }
            prefs[Keys.PORTALS_JSON] = PortalJsonCodec.encode(current)
            if (prefs[Keys.SELECTED_PORTAL_ID] == portalId) {
                prefs.remove(Keys.SELECTED_PORTAL_ID)
            }
        }
    }

    override suspend fun importPortals(portals: List<SchoolPortal>): Int {
        if (portals.isEmpty()) return 0
        val sanitized = portals.map { portal ->
            SchoolPortal(
                id = UUID.randomUUID().toString(),
                name = portal.name.trim(),
                url = UrlSanitizer.normalizeBaseUrl(portal.url),
                customUserAgent = portal.customUserAgent.trim(),
                examKey = portal.examKey.trim(),
                customAppSignature = portal.customAppSignature.trim()
            )
        }
        dataStore.edit { prefs ->
            val current = PortalJsonCodec.decode(prefs[Keys.PORTALS_JSON]).toMutableList()
            current.addAll(sanitized)
            prefs[Keys.PORTALS_JSON] = PortalJsonCodec.encode(current)
            prefs[Keys.SELECTED_PORTAL_ID] = sanitized.first().id
        }
        return sanitized.size
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.code
            prefs.remove(Keys.DARK_THEME)
        }
    }

    override suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = language.code
        }
    }

    override suspend fun setSelectedPortalId(portalId: String?) {
        dataStore.edit { prefs ->
            if (portalId.isNullOrBlank()) {
                prefs.remove(Keys.SELECTED_PORTAL_ID)
            } else {
                prefs[Keys.SELECTED_PORTAL_ID] = portalId
            }
        }
    }

    override suspend fun setSafeMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SAFE_MODE] = enabled
        }
    }
}
