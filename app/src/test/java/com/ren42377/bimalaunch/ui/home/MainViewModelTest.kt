package com.ren42377.bimalaunch.ui.home

import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.AppSettings
import com.ren42377.bimalaunch.data.model.AppThemeMode
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.data.repository.PortalRepository
import com.ren42377.bimalaunch.data.repository.SettingsRepository
import com.ren42377.bimalaunch.security.UrlSanitizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsWithEmptyPortalsAndNoSelectedSchool() = runTest {
        val repo = FakeStorage()
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isLoaded)
        assertTrue(state.portals.isEmpty())
        assertNull(state.selectedPortal)
        assertFalse(state.hasCompletedOnboarding)
        job.cancel()
    }

    @Test
    fun addingPortalSelectsItAndPreservesEmptyCustomFields() = runTest {
        val repo = FakeStorage()
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.savePortal(
            editingPortalId = null,
            name = "Sekolah Contoh",
            url = "cbt-contoh.sch.id",
            customUserAgent = "",
            examKey = "",
            customAppSignature = ""
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.portals.size)
        val portal = state.selectedPortal!!
        assertEquals("Sekolah Contoh", portal.name)
        assertEquals("https://cbt-contoh.sch.id", portal.url)
        assertEquals("", portal.customUserAgent)
        assertEquals("", portal.examKey)
        assertEquals("", portal.customAppSignature)

        viewModel.deletePortal(portal.id)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.portals.isEmpty())
        assertNull(viewModel.uiState.value.selectedPortal)
        job.cancel()
    }

    @Test
    fun togglesLanguageThemeAndOnboarding() = runTest {
        val repo = FakeStorage()
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        assertTrue(viewModel.uiState.value.themeMode.resolveDarkTheme(systemIsDark = true))
        assertFalse(viewModel.uiState.value.themeMode.resolveDarkTheme(systemIsDark = false))

        viewModel.completeOnboarding()
        viewModel.toggleTheme(systemIsDark = false)
        viewModel.toggleLanguage()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.hasCompletedOnboarding)
        assertEquals(AppThemeMode.DARK, state.themeMode)
        assertEquals(AppLanguage.EN, state.language)

        // Toggling back to the system theme restores adaptive SYSTEM mode.
        viewModel.toggleTheme(systemIsDark = false)
        advanceUntilIdle()
        assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        job.cancel()
    }

    @Test
    fun adaptiveToggleOverridesAndReturnsToSystemInDarkMode() = runTest {
        val repo = FakeStorage()
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.toggleTheme(systemIsDark = true)
        advanceUntilIdle()
        assertEquals(AppThemeMode.LIGHT, viewModel.uiState.value.themeMode)

        viewModel.toggleTheme(systemIsDark = true)
        advanceUntilIdle()
        assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        job.cancel()
    }

    @Test
    fun importsPortalsFromJsonAndSelectsFirstImported() = runTest {
        val repo = FakeStorage()
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        var importedCount = -1
        viewModel.importPortalsFromJson(
            """[{"name":"SMAN 1","url":"cbt1.sch.id"},{"name":"SMAN 2","url":"https://cbt2.sch.id"}]"""
        ) { count ->
            importedCount = count
        }
        advanceUntilIdle()

        assertEquals(2, importedCount)
        assertEquals(2, viewModel.uiState.value.portals.size)
        assertEquals("SMAN 1", viewModel.uiState.value.selectedPortal?.name)
        assertEquals("https://cbt1.sch.id", viewModel.uiState.value.selectedPortal?.url)
        job.cancel()
    }

    @Test
    fun safeModeDefaultsOffAndFollowsToggles() = runTest {
        val repo = FakeStorage()
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        // Safe Mode starts off so the visibility spoof is active by default.
        assertFalse(viewModel.uiState.value.safeMode)

        viewModel.setSafeMode(true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.safeMode)

        viewModel.setSafeMode(false)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.safeMode)
        job.cancel()
    }

    @Test
    fun safeModeAppliesBeforePersistenceCompletes() = runTest {
        val repo = FakeStorage()
        val writeGate = CompletableDeferred<Unit>()
        repo.safeModeWriteGate = writeGate
        val viewModel = MainViewModel(repo, repo)
        val job = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.setSafeMode(true)
        runCurrent()

        // The UI reflects the toggle while the DataStore write is still pending.
        assertTrue(viewModel.uiState.value.safeMode)

        writeGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.safeMode)
        job.cancel()
    }

    private class FakeStorage : PortalRepository, SettingsRepository {
        private val portalsFlow = MutableStateFlow<List<SchoolPortal>>(emptyList())
        private val settingsFlow = MutableStateFlow(AppSettings())
        private var counter = 0

        var safeModeWriteGate: CompletableDeferred<Unit>? = null

        override val portals: Flow<List<SchoolPortal>> = portalsFlow
        override val settings: Flow<AppSettings> = settingsFlow

        override suspend fun addPortal(
            name: String,
            url: String,
            customUserAgent: String,
            examKey: String,
            customAppSignature: String
        ): SchoolPortal {
            val portal = SchoolPortal(
                id = "portal-${++counter}",
                name = name.trim(),
                url = UrlSanitizer.normalizeBaseUrl(url),
                customUserAgent = customUserAgent.trim(),
                examKey = examKey.trim(),
                customAppSignature = customAppSignature.trim()
            )
            portalsFlow.value = portalsFlow.value + portal
            settingsFlow.value = settingsFlow.value.copy(selectedPortalId = portal.id)
            return portal
        }

        override suspend fun updatePortal(portal: SchoolPortal) {
            portalsFlow.value = portalsFlow.value.map {
                if (it.id == portal.id) portal else it
            }
        }

        override suspend fun deletePortal(portalId: String) {
            portalsFlow.value = portalsFlow.value.filterNot { it.id == portalId }
            if (settingsFlow.value.selectedPortalId == portalId) {
                settingsFlow.value = settingsFlow.value.copy(selectedPortalId = null)
            }
        }

        override suspend fun importPortals(portals: List<SchoolPortal>): Int {
            if (portals.isEmpty()) return 0
            val imported = portals.map { portal ->
                portal.copy(
                    id = "portal-${++counter}",
                    name = portal.name.trim(),
                    url = UrlSanitizer.normalizeBaseUrl(portal.url)
                )
            }
            portalsFlow.value = portalsFlow.value + imported
            settingsFlow.value = settingsFlow.value.copy(selectedPortalId = imported.first().id)
            return imported.size
        }

        override suspend fun setOnboardingCompleted(completed: Boolean) {
            settingsFlow.value = settingsFlow.value.copy(hasCompletedOnboarding = completed)
        }

        override suspend fun setThemeMode(mode: AppThemeMode) {
            settingsFlow.value = settingsFlow.value.copy(themeMode = mode)
        }

        override suspend fun setLanguage(language: AppLanguage) {
            settingsFlow.value = settingsFlow.value.copy(language = language)
        }

        override suspend fun setSelectedPortalId(portalId: String?) {
            settingsFlow.value = settingsFlow.value.copy(selectedPortalId = portalId)
        }

        override suspend fun setSafeMode(enabled: Boolean) {
            safeModeWriteGate?.await()
            safeModeWriteGate = null
            settingsFlow.value = settingsFlow.value.copy(safeMode = enabled)
        }
    }
}
