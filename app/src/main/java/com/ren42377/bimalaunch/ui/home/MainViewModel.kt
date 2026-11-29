package com.ren42377.bimalaunch.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ren42377.bimalaunch.data.local.PortalJsonCodec
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.AppThemeMode
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.data.repository.PortalRepository
import com.ren42377.bimalaunch.data.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Immutable UI state for onboarding, home portal selection, theme, and language preferences.
 */
data class MainUiState(
    val isLoaded: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ID,
    val portals: List<SchoolPortal> = emptyList(),
    val selectedPortalId: String? = null,
    val safeMode: Boolean = false
) {
    val selectedPortal: SchoolPortal?
        get() = portals.firstOrNull { it.id == selectedPortalId }
}

/**
 * Coordinates portal CRUD actions and persisted UI preferences via unidirectional data flow.
 */
class MainViewModel(
    private val portalRepository: PortalRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val safeModeOverride = MutableStateFlow<Boolean?>(null)

    val uiState: StateFlow<MainUiState> = combine(
        portalRepository.portals,
        settingsRepository.settings,
        safeModeOverride
    ) { portals, settings, safeModeOverrideValue ->
        MainUiState(
            isLoaded = true,
            hasCompletedOnboarding = settings.hasCompletedOnboarding,
            themeMode = settings.themeMode,
            language = settings.language,
            portals = portals,
            selectedPortalId = settings.selectedPortalId,
            safeMode = safeModeOverrideValue ?: settings.safeMode
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    init {
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.safeMode }
                .distinctUntilChanged()
                .collect { persisted ->
                    if (safeModeOverride.value == persisted) {
                        safeModeOverride.value = null
                    }
                }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(true)
        }
    }

    /**
     * Toggles between light and dark, returning to [AppThemeMode.SYSTEM] when the target
     * matches the current system theme so adaptive behavior stays intact.
     */
    fun toggleTheme(systemIsDark: Boolean) {
        val currentEffectiveDark = uiState.value.themeMode.resolveDarkTheme(systemIsDark)
        val nextDark = !currentEffectiveDark
        val nextMode = when {
            nextDark == systemIsDark -> AppThemeMode.SYSTEM
            nextDark -> AppThemeMode.DARK
            else -> AppThemeMode.LIGHT
        }
        viewModelScope.launch {
            settingsRepository.setThemeMode(nextMode)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
        }
    }

    fun toggleLanguage() {
        val next = if (uiState.value.language == AppLanguage.ID) {
            AppLanguage.EN
        } else {
            AppLanguage.ID
        }
        viewModelScope.launch {
            settingsRepository.setLanguage(next)
        }
    }

    fun setSafeMode(enabled: Boolean) {
        // Apply the new value immediately so entering the exam cannot read a stale
        // value while the DataStore write is still in flight.
        safeModeOverride.value = enabled
        viewModelScope.launch {
            try {
                settingsRepository.setSafeMode(enabled)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Fall back to the persisted value when the write fails.
                if (safeModeOverride.value == enabled) {
                    safeModeOverride.value = null
                }
            }
        }
    }

    fun selectPortal(portalId: String) {
        viewModelScope.launch {
            settingsRepository.setSelectedPortalId(portalId)
        }
    }

    fun savePortal(
        editingPortalId: String?,
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ) {
        viewModelScope.launch {
            if (editingPortalId == null) {
                portalRepository.addPortal(
                    name = name,
                    url = url,
                    customUserAgent = customUserAgent,
                    examKey = examKey,
                    customAppSignature = customAppSignature
                )
            } else {
                portalRepository.updatePortal(
                    SchoolPortal(
                        id = editingPortalId,
                        name = name,
                        url = url,
                        customUserAgent = customUserAgent,
                        examKey = examKey,
                        customAppSignature = customAppSignature
                    )
                )
            }
        }
    }

    fun deletePortal(portalId: String) {
        viewModelScope.launch {
            portalRepository.deletePortal(portalId)
        }
    }

    fun importPortalsFromJson(rawJson: String, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val decoded = PortalJsonCodec.decodeForImport(rawJson)
            val importedCount = if (decoded.isEmpty()) {
                0
            } else {
                portalRepository.importPortals(decoded)
            }
            onResult(importedCount)
        }
    }

    companion object {
        fun provideFactory(
            portalRepository: PortalRepository,
            settingsRepository: SettingsRepository
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(portalRepository, settingsRepository) as T
                }
            }
        }
    }
}
