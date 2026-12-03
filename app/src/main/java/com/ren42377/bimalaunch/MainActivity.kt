package com.ren42377.bimalaunch

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.auto.AutoMode
import com.ren42377.bimalaunch.ai.auto.AutoModelOption
import com.ren42377.bimalaunch.ai.auto.AutoModelResolver
import com.ren42377.bimalaunch.ai.auto.AutoSettings
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.ui.ai.ModelPickerSheet
import com.ren42377.bimalaunch.ui.ai.ProtocolChooserDialog
import com.ren42377.bimalaunch.ui.ai.ProviderEditorScreen
import com.ren42377.bimalaunch.ui.ai.filteredProviders
import com.ren42377.bimalaunch.ui.components.BrandHeader
import com.ren42377.bimalaunch.ui.components.DecorativeBackground
import com.ren42377.bimalaunch.ui.components.FloatingBottomBar
import com.ren42377.bimalaunch.ui.components.MainTab
import com.ren42377.bimalaunch.ui.home.AddSchoolDialog
import com.ren42377.bimalaunch.ui.home.HomeScreen
import com.ren42377.bimalaunch.ui.home.MainUiState
import com.ren42377.bimalaunch.ui.home.MainViewModel
import com.ren42377.bimalaunch.ui.onboarding.OnboardingScreen
import com.ren42377.bimalaunch.ui.onboarding.OnboardingStep
import com.ren42377.bimalaunch.ui.settings.SettingsScreen
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaLaunchTheme
import com.ren42377.bimalaunch.ui.theme.BimaMotion

/**
 * Primary launcher activity hosting initial setup (onboarding), home portal selection,
 * and the settings tab. Launches [ExamActivity] as a separate activity for exam sessions.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val container = (application as BimaLaunchApplication).container
        MainViewModel.provideFactory(
            portalRepository = container.portalRepository,
            settingsRepository = container.settingsRepository
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val chatController = remember {
                (application as BimaLaunchApplication).container.chatController
            }
            val autoController = remember {
                (application as BimaLaunchApplication).container.autoController
            }
            val chatState by chatController.state.collectAsState()
            val autoSettings by autoController.settings.collectAsState()
            val uiState by viewModel.uiState.collectAsState()

            LaunchedEffect(uiState.isLoaded, uiState.safeMode, autoSettings.mode) {
                if (uiState.isLoaded && uiState.safeMode && autoSettings.mode == AutoMode.FAST) {
                    autoController.setAutoMode(AutoMode.BALANCE, safeMode = false)
                }
            }
            val systemIsDark = isSystemInDarkTheme()
            val isDarkTheme = uiState.themeMode.resolveDarkTheme(systemIsDark)
            var displayedLanguage by remember { mutableStateOf(uiState.language) }
            var languageInitialized by remember { mutableStateOf(false) }
            val languageFadeAnim = remember { Animatable(1f) }
            LaunchedEffect(uiState.isLoaded, uiState.language) {
                if (!uiState.isLoaded) return@LaunchedEffect
                if (!languageInitialized) {
                    displayedLanguage = uiState.language
                    languageFadeAnim.snapTo(1f)
                    languageInitialized = true
                    return@LaunchedEffect
                }
                if (uiState.language != displayedLanguage) {
                    languageFadeAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 120, easing = BimaMotion.EaseOutSnappy)
                    )
                    displayedLanguage = uiState.language
                    languageFadeAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                    )
                } else if (languageFadeAnim.value < 1f) {
                    languageFadeAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                    )
                }
            }
            val strings = AppStrings.forLanguage(displayedLanguage)
            val currentStrings by rememberUpdatedState(strings)
            var onboardingStepIndex by rememberSaveable { mutableIntStateOf(0) }
            var activeTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
            var showProtocolChooser by rememberSaveable { mutableStateOf(false) }
            var editorProtocolName by rememberSaveable { mutableStateOf<String?>(null) }
            var editorExistingProviderId by rememberSaveable { mutableStateOf<String?>(null) }
            val editorTarget = editorProtocolName?.let { protocolName ->
                val protocol = Protocol.entries.find { it.name == protocolName } ?: return@let null
                val existingId = editorExistingProviderId
                val existing = existingId?.let { id -> chatState.providers.find { it.id == id } }
                if (existingId != null && existing == null) {
                    null
                } else {
                    ProviderEditorTarget(protocol, existing)
                }
            }
            var lastEditorTarget by remember { mutableStateOf<ProviderEditorTarget?>(null) }
            if (editorTarget != null) {
                lastEditorTarget = editorTarget
            }

            fun closeProviderEditor() {
                editorProtocolName = null
                editorExistingProviderId = null
            }

            BackHandler(enabled = editorTarget != null) {
                chatController.cancelOAuthLogin()
                closeProviderEditor()
            }

            val jsonImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                lifecycleScope.launch {
                    val rawJson = withContext(Dispatchers.IO) {
                        readJsonTextFromUri(uri)
                    }
                    if (rawJson == null) {
                        Toast.makeText(
                            this@MainActivity,
                            currentStrings.importJsonReadError,
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        viewModel.importPortalsFromJson(rawJson) { importedCount ->
                            val message = if (importedCount > 0) {
                                String.format(currentStrings.importJsonSuccess, importedCount)
                            } else {
                                currentStrings.importJsonInvalid
                            }
                            Toast.makeText(
                                this@MainActivity,
                                message,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                onboardingStepIndex = OnboardingStep.INSTALL_PACKAGES.index
            }

            val installPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) {
                if (packageManager.canRequestPackageInstalls()) {
                    onboardingStepIndex = OnboardingStep.AI_PROVIDERS.index
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        currentStrings.onboardingInstallDeniedHint,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            BimaLaunchTheme(
                darkTheme = isDarkTheme,
                textAlphaState = languageFadeAnim.asState()
            ) {
                val rootStage = when {
                    !uiState.isLoaded -> RootStage.LOADING
                    editorTarget != null -> RootStage.PROVIDER_EDITOR
                    !uiState.hasCompletedOnboarding -> RootStage.ONBOARDING
                    else -> RootStage.MAIN
                }

                DecorativeBackground {
                    AnimatedContent(
                        targetState = rootStage,
                        transitionSpec = {
                            fadeIn(
                                animationSpec = tween(
                                    durationMillis = 320,
                                    easing = BimaMotion.EaseOutSnappy
                                )
                            ) togetherWith fadeOut(
                                animationSpec = tween(
                                    durationMillis = 200,
                                    easing = BimaMotion.EaseOutSnappy
                                )
                            )
                        },
                        label = "rootStageTransition"
                    ) { stage ->
                        when (stage) {
                            RootStage.LOADING -> {
                                Box(modifier = Modifier.fillMaxSize())
                            }

                            RootStage.ONBOARDING -> {
                            val currentStep = OnboardingStep.entries
                                .getOrElse(onboardingStepIndex) { OnboardingStep.NOTIFICATIONS }
                            val connectedExtraProviderCount = remember(chatState.providers) {
                                chatState.providers.count {
                                    it.protocol != Protocol.OpenCode && chatController.hasCredentials(it)
                                }
                            }

                            OnboardingScreen(
                                step = currentStep,
                                strings = strings,
                                connectedExtraProviderCount = connectedExtraProviderCount,
                                onAllowNotificationsClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    } else {
                                        onboardingStepIndex = OnboardingStep.INSTALL_PACKAGES.index
                                    }
                                },
                                onAllowInstallClick = {
                                    if (packageManager.canRequestPackageInstalls()) {
                                        onboardingStepIndex = OnboardingStep.AI_PROVIDERS.index
                                    } else {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:$packageName")
                                        )
                                        try {
                                            installPermissionLauncher.launch(intent)
                                        } catch (_: ActivityNotFoundException) {
                                            val fallbackIntent = Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.parse("package:$packageName")
                                            )
                                            installPermissionLauncher.launch(fallbackIntent)
                                        }
                                    }
                                },
                                onConfigureAiProvidersClick = {
                                    showProtocolChooser = true
                                },
                                onCompleteOnboardingClick = {
                                    viewModel.completeOnboarding()
                                },
                                onSkipStepClick = {
                                    when (currentStep) {
                                        OnboardingStep.NOTIFICATIONS -> {
                                            onboardingStepIndex = OnboardingStep.INSTALL_PACKAGES.index
                                        }
                                        OnboardingStep.INSTALL_PACKAGES -> {
                                            onboardingStepIndex = OnboardingStep.AI_PROVIDERS.index
                                        }
                                        OnboardingStep.AI_PROVIDERS -> {
                                            viewModel.completeOnboarding()
                                        }
                                    }
                                },
                                onBackToPreviousStep = {
                                    onboardingStepIndex = when (currentStep) {
                                        OnboardingStep.AI_PROVIDERS -> OnboardingStep.INSTALL_PACKAGES.index
                                        else -> OnboardingStep.NOTIFICATIONS.index
                                    }
                                }
                            )
                        }

                        RootStage.MAIN -> {
                            val resolvedVision = remember(autoSettings.visionModel, chatState) {
                                AutoModelResolver.resolveVisionModel(
                                    preferred = autoSettings.visionModel,
                                    chatState = chatState,
                                    hasCredentials = chatController::hasCredentials
                                )
                            }
                            val resolvedAnswer = remember(autoSettings.answerModel, chatState) {
                                AutoModelResolver.resolveAnswerModel(
                                    preferred = autoSettings.answerModel,
                                    chatState = chatState,
                                    hasCredentials = chatController::hasCredentials
                                )
                            }
                            MainLauncherScaffold(
                                uiState = uiState,
                                activeTab = activeTab,
                                onSelectTab = { activeTab = it },
                                isDarkTheme = isDarkTheme,
                                strings = strings,
                                providers = chatState.providers,
                                hasProviderCredentials = { chatController.hasCredentials(it) },
                                autoController = autoController,
                                autoSettings = autoSettings,
                                resolvedAutoVisionModel = resolvedVision,
                                resolvedAutoAnswerModel = resolvedAnswer,
                                onAddProvider = { showProtocolChooser = true },
                                onEditProvider = { provider ->
                                    editorProtocolName = provider.protocol.name
                                    editorExistingProviderId = provider.id
                                },
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                onToggleTheme = { viewModel.toggleTheme(systemIsDark) },
                                onToggleSafeMode = { enabled ->
                                    viewModel.setSafeMode(enabled)
                                    if (enabled && autoSettings.mode == AutoMode.FAST) {
                                        autoController.setAutoMode(AutoMode.BALANCE, safeMode = enabled)
                                    }
                                },
                                onEnterExam = { portal ->
                                    val intent = ExamActivity.createIntent(
                                        context = this@MainActivity,
                                        portal = portal,
                                        isDarkTheme = isDarkTheme,
                                        languageCode = uiState.language.code,
                                        safeMode = uiState.safeMode
                                    )
                                    startActivity(intent)
                                },
                                onSelectPortal = { portalId -> viewModel.selectPortal(portalId) },
                                onSavePortal = { editingId, name, url, customUa, examKey, customSig ->
                                    viewModel.savePortal(
                                        editingId,
                                        name,
                                        url,
                                        customUa,
                                        examKey,
                                        customSig
                                    )
                                },
                                onDeletePortal = { portalId -> viewModel.deletePortal(portalId) },
                                onImportJson = {
                                    jsonImportLauncher.launch(arrayOf("*/*"))
                                },
                                onOpenGithub = {
                                    openExternalUrl(GITHUB_URL, strings.linkOpenFailed)
                                },
                                onOpenWhatsapp = {
                                    openExternalUrl(WHATSAPP_URL, strings.linkOpenFailed)
                                }
                            )
                        }

                        RootStage.PROVIDER_EDITOR -> {
                            val target = editorTarget ?: lastEditorTarget
                            if (target != null) {
                                ProviderEditorScreen(
                                    chat = chatController,
                                    protocol = target.protocol,
                                    existing = target.existing,
                                    onBack = { closeProviderEditor() },
                                    onSaved = { closeProviderEditor() },
                                    onDeleted = { closeProviderEditor() }
                                )
                            }
                        }
                    }
                }

                    ProtocolChooserDialog(
                        visible = showProtocolChooser,
                        onSelect = { protocol ->
                            showProtocolChooser = false
                            editorProtocolName = protocol.name
                            editorExistingProviderId = null
                        },
                        onDismiss = { showProtocolChooser = false }
                    )
                }
            }
        }
    }

    private fun readJsonTextFromUri(uri: Uri): String? {
        return try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                val maxBytes = 1024 * 1024
                val output = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = inputStream.read(chunk)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) {
                        return null
                    }
                    output.write(chunk, 0, read)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun openExternalUrl(url: String, errorMessage: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val GITHUB_URL = "https://github.com/Ren42377"
        private const val WHATSAPP_URL = "https://wa.me/6285668269648"
    }
}

private enum class RootStage {
    LOADING,
    ONBOARDING,
    MAIN,
    PROVIDER_EDITOR
}

private data class ProviderEditorTarget(
    val protocol: Protocol,
    val existing: ProviderConfig?
)

@Composable
private fun MainLauncherScaffold(
    uiState: MainUiState,
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    isDarkTheme: Boolean,
    strings: AppStrings,
    providers: List<ProviderConfig>,
    hasProviderCredentials: (ProviderConfig) -> Boolean,
    autoController: AutoController,
    autoSettings: AutoSettings,
    resolvedAutoVisionModel: AutoModelOption?,
    resolvedAutoAnswerModel: AutoModelOption?,
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderConfig) -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onEnterExam: (SchoolPortal) -> Unit,
    onSelectPortal: (String) -> Unit,
    onSavePortal: (String?, String, String, String, String, String) -> Unit,
    onDeletePortal: (String) -> Unit,
    onImportJson: () -> Unit,
    onOpenGithub: () -> Unit,
    onOpenWhatsapp: () -> Unit
) {
    var showBottomBar by remember { mutableStateOf(false) }
    var playHomeEntrance by rememberSaveable { mutableStateOf(true) }
    var showPortalDialog by remember { mutableStateOf(false) }
    var editingPortal by remember { mutableStateOf<SchoolPortal?>(null) }
    var portalDialogSourceBounds by remember { mutableStateOf<Rect?>(null) }
    var autoPickerTargetName by rememberSaveable { mutableStateOf<String?>(null) }
    var lastAutoPickerTargetName by remember { mutableStateOf("VISION") }
    if (autoPickerTargetName != null) {
        lastAutoPickerTargetName = autoPickerTargetName!!
    }

    LaunchedEffect(Unit) {
        showBottomBar = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            BrandHeader(
                brandName = strings.brandName,
                showControls = true,
                language = uiState.language,
                isDarkTheme = isDarkTheme,
                onToggleLanguage = onToggleLanguage,
                onToggleTheme = onToggleTheme
            )

            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val movingForward = targetState.ordinal > initialState.ordinal
                    val enterSlide = slideInHorizontally(
                        animationSpec = tween(
                            durationMillis = 320,
                            easing = BimaMotion.EaseOutSnappy
                        ),
                        initialOffsetX = { width ->
                            if (movingForward) width else -width
                        }
                    )
                    val exitSlide = slideOutHorizontally(
                        animationSpec = tween(
                            durationMillis = 320,
                            easing = BimaMotion.EaseOutSnappy
                        ),
                        targetOffsetX = { width ->
                            if (movingForward) -width else width
                        }
                    )
                    (enterSlide + fadeIn(tween(220))) togetherWith
                        (exitSlide + fadeOut(tween(180)))
                },
                label = "mainTabSlideTransition",
                modifier = Modifier.weight(1f)
            ) { tab ->
                when (tab) {
                    MainTab.HOME -> HomeScreen(
                        uiState = uiState,
                        strings = strings,
                        playEntranceAnimation = playHomeEntrance,
                        onEntranceFinished = { playHomeEntrance = false },
                        onEnterExam = onEnterExam,
                        onSelectPortal = onSelectPortal,
                        onOpenPortalDialog = { portal, sourceBounds ->
                            editingPortal = portal
                            portalDialogSourceBounds = sourceBounds
                            showPortalDialog = true
                        },
                        onImportJson = onImportJson,
                        onDeletePortal = onDeletePortal,
                        onOpenGithub = onOpenGithub,
                        onOpenWhatsapp = onOpenWhatsapp
                    )

                    MainTab.SETTINGS -> SettingsScreen(
                        strings = strings,
                        safeMode = uiState.safeMode,
                        providers = providers,
                        hasProviderCredentials = hasProviderCredentials,
                        autoSettings = autoSettings,
                        resolvedAutoVisionModel = resolvedAutoVisionModel,
                        resolvedAutoAnswerModel = resolvedAutoAnswerModel,
                        onToggleSafeMode = onToggleSafeMode,
                        onAddProvider = onAddProvider,
                        onEditProvider = onEditProvider,
                        onOpenAutoVisionPicker = { autoPickerTargetName = "VISION" },
                        onOpenAutoAnswerPicker = { autoPickerTargetName = "ANSWER" },
                        onSelectAutoMode = { autoController.setAutoMode(it, safeMode = uiState.safeMode) },
                        onSelectAutoRuntime = { autoController.setRuntime(it) },
                        onSelectAutoThreads = { autoController.setCpuThreads(it) }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(
                animationSpec = tween(
                    durationMillis = 480,
                    delayMillis = 160,
                    easing = BimaMotion.EaseOutSnappy
                ),
                initialOffsetY = { fullHeight -> fullHeight + 120 }
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 320,
                    delayMillis = 160,
                    easing = BimaMotion.EaseOutSnappy
                )
            ),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            FloatingBottomBar(
                selectedTab = activeTab,
                strings = strings,
                onSelectTab = {
                    playHomeEntrance = false
                    onSelectTab(it)
                }
            )
        }

        AddSchoolDialog(
            visible = showPortalDialog,
            strings = strings,
            editingPortal = editingPortal,
            sourceBounds = portalDialogSourceBounds,
            onDismiss = { showPortalDialog = false },
            onSave = { name, url, customUserAgent, examKey, customAppSignature ->
                onSavePortal(
                    editingPortal?.id,
                    name,
                    url,
                    customUserAgent,
                    examKey,
                    customAppSignature
                )
                showPortalDialog = false
            }
        )

        val autoPickerVisible = activeTab == MainTab.SETTINGS && autoPickerTargetName != null
        BackHandler(enabled = autoPickerVisible) {
            autoPickerTargetName = null
        }
        AnimatedVisibility(
            visible = autoPickerVisible,
            enter = fadeIn(
                animationSpec = tween(durationMillis = 220, easing = BimaMotion.EaseOutSnappy)
            ),
            exit = fadeOut(
                animationSpec = tween(durationMillis = 160, easing = BimaMotion.EaseOutSnappy)
            )
        ) {
            val pickingVision = lastAutoPickerTargetName == "VISION"
            val pickerProviders = remember(providers, pickingVision, hasProviderCredentials) {
                filteredProviders(providers, hasProviderCredentials, requireImages = pickingVision)
            }
            val currentSelection = if (pickingVision) resolvedAutoVisionModel else resolvedAutoAnswerModel
            ModelPickerSheet(
                providers = pickerProviders,
                active = currentSelection?.toResolvedModel(),
                onSelectModel = { providerId, modelId ->
                    if (pickingVision) {
                        autoController.setVisionModel(providerId, modelId)
                    } else {
                        autoController.setAnswerModel(providerId, modelId)
                    }
                },
                onSelectEffort = { effort ->
                    if (pickingVision) {
                        autoController.setVisionEffort(effort)
                    } else {
                        autoController.setAnswerEffort(effort)
                    }
                },
                onDismiss = { autoPickerTargetName = null },
                title = if (pickingVision) strings.settingsAutoPickVisionTitle else strings.settingsAutoPickAnswerTitle,
                showEfforts = true,
                emptyMessage = if (pickingVision) {
                    strings.settingsAutoNoVisionModels
                } else {
                    strings.settingsAutoNoAnswerModels
                },
                maxSheetHeight = 520.dp,
                sheetModifier = Modifier
                    .systemBarsPadding()
                    .imePadding()
            )
        }
    }
}
