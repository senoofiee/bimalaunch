package com.ren42377.bimalaunch.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.data.repository.PortalRepository
import com.ren42377.bimalaunch.data.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Immutable UI state for onboarding, home portal selection, theme, and language preferences.
 */
data class MainUiState(
    val isLoaded: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val isDarkTheme: Boolean = false,
    val language: AppLanguage = AppLanguage.ID,
    val portals: List<SchoolPortal> = emptyList(),
    val selectedPortalId: String? = null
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

    val uiState: StateFlow<MainUiState> = combine(
        portalRepository.portals,
        settingsRepository.settings
    ) { portals, settings ->
        MainUiState(
            isLoaded = true,
            hasCompletedOnboarding = settings.hasCompletedOnboarding,
            isDarkTheme = settings.isDarkTheme,
            language = settings.language,
            portals = portals,
            selectedPortalId = settings.selectedPortalId
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(true)
        }
    }

    fun toggleTheme() {
        val next = !uiState.value.isDarkTheme
        viewModelScope.launch {
            settingsRepository.setDarkTheme(next)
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
