package com.ren42377.bimalaunch.data.model

/**
 * Supported interface languages in BimaLaunch.
 */
enum class AppLanguage(val code: String) {
    ID("id"),
    EN("en");

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ID
        }
    }
}

/**
 * Persisted application preferences for onboarding, theme, language, and active school selection.
 */
data class AppSettings(
    val hasCompletedOnboarding: Boolean = false,
    val isDarkTheme: Boolean = false,
    val language: AppLanguage = AppLanguage.ID,
    val selectedPortalId: String? = null
)
