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
 * Theme resolution strategy supporting adaptive system mode as well as manual overrides.
 */
enum class AppThemeMode(val code: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun resolveDarkTheme(systemIsDark: Boolean): Boolean {
        return when (this) {
            SYSTEM -> systemIsDark
            LIGHT -> false
            DARK -> true
        }
    }

    companion object {
        fun fromCode(code: String?): AppThemeMode {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
        }
    }
}

/**
 * Persisted application preferences for onboarding, theme, language, and active school selection.
 */
data class AppSettings(
    val hasCompletedOnboarding: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ID,
    val selectedPortalId: String? = null,
    val safeMode: Boolean = false
)
