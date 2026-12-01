package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.AuthScreen
import com.example.auth.GoogleAuthHelper
import com.example.data.FirestoreRepository
import com.example.data.GuestSessionData
import com.example.data.PreferencesRepository
import com.example.model.ChatMode
import com.example.model.ThemeMode
import com.example.model.UiState
import com.example.ui.components.GuestExpiredLockOverlay
import com.example.ui.components.GuestTimerBanner
import com.example.ui.components.MaintenanceOverlayCard
import kotlinx.coroutines.launch
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreateImageScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.VoiceScreen
import com.example.ui.theme.SmartAITheme
import com.example.util.BilingualStrings
import com.example.util.configureAppCheck
import com.example.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

enum class MainTab(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", Icons.Filled.Home, Icons.Outlined.Home),
    CHAT("chat", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat),
    CREATE("create", Icons.Filled.Image, Icons.Outlined.Image),
    VOICE("voice", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    PROFILE("profile", Icons.Filled.Person, Icons.Outlined.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { PreferencesRepository(context) }
    val guestSession by prefsRepo.guestSession.collectAsStateWithLifecycle(initialValue = GuestSessionData())

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(currentUser) {
        if (currentUser != null && guestSession.isActive) {
            prefsRepo.exitGuestSession()
        }
    }

    val user = currentUser
    if (user != null) {
        key(user.uid) {
            val viewModel: MainViewModel = viewModel(
                key = user.uid,
                factory = MainViewModel.provideFactory(user.uid)
            )
            MainAppShell(
                viewModel = viewModel,
                onExitGuest = {}
            )
        }
    } else if (guestSession.isActive && guestSession.guestId.isNotBlank()) {
        key(guestSession.guestId) {
            val viewModel: MainViewModel = viewModel(
                key = guestSession.guestId,
                factory = MainViewModel.provideFactory(
                    currentUserId = guestSession.guestId,
                    guestStartedAtMillis = guestSession.startedAtMillis
                )
            )
            MainAppShell(
                viewModel = viewModel,
                onExitGuest = {
                    scope.launch { prefsRepo.exitGuestSession() }
                }
            )
        }
    } else {
        SmartAITheme(themeMode = ThemeMode.DARK) {
            Surface(modifier = Modifier.fillMaxSize()) {
                AuthScreen(
                    guestSession = guestSession,
                    onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                    onSkipLoginGuest = {
                        scope.launch {
                            prefsRepo.startOrResumeGuestSession()
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun MainAppShell(
    viewModel: MainViewModel,
    onExitGuest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val textTalkLanguage by viewModel.textTalkLanguage.collectAsStateWithLifecycle()
    val voiceOption by viewModel.voiceOption.collectAsStateWithLifecycle()
    val handsFreeMode by viewModel.handsFreeMode.collectAsStateWithLifecycle()
    val guestRemainingMillis by viewModel.guestRemainingMillis.collectAsStateWithLifecycle()
    val isGuestExpired by viewModel.isGuestExpired.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val savedImagesState by viewModel.savedImagesState.collectAsStateWithLifecycle()
    val chatMode by viewModel.chatMode.collectAsStateWithLifecycle()
    val highThinkingEnabled by viewModel.highThinkingEnabled.collectAsStateWithLifecycle()
    val searchGroundingEnabled by viewModel.searchGroundingEnabled.collectAsStateWithLifecycle()
    val chatStreaming by viewModel.chatStreaming.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val ttsError by viewModel.ttsError.collectAsStateWithLifecycle()
    val imageGenState by viewModel.imageGenState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val voiceMuted by viewModel.voiceMuted.collectAsStateWithLifecycle()
    val humanTalkStyle by viewModel.humanTalkStyle.collectAsStateWithLifecycle()
    val voiceCallSeconds by viewModel.voiceCallSeconds.collectAsStateWithLifecycle()
    val voiceTranscripts by viewModel.voiceTranscripts.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var showAdminDashboard by remember { mutableStateOf(false) }
    var pendingImagePrompt by remember { mutableStateOf<String?>(null) }
    var isUpgradingWithGoogle by remember { mutableStateOf(false) }
    var upgradeErrorMessage by remember { mutableStateOf<String?>(null) }

    val launchGoogleUpgrade = {
        upgradeErrorMessage = null
        isUpgradingWithGoogle = true
        GoogleAuthHelper.onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isUpgradingWithGoogle = false
                onExitGuest()
            },
            onAuthError = { msg ->
                isUpgradingWithGoogle = false
                upgradeErrorMessage = msg
            },
            scope = scope,
            onAuthCancelled = {
                isUpgradingWithGoogle = false
            }
        )
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusBanner()
        }
    }

    val profile = (userProfileState as? UiState.Success)?.data
    val isAdmin = !viewModel.isGuest && (profile?.role == "admin" ||
        profile?.email.equals(FirestoreRepository.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = false))
    val copy = BilingualStrings.forLanguage(appLanguage)

    fun tabLabel(tab: MainTab): String = when (tab) {
        MainTab.HOME -> copy.navHome
        MainTab.CHAT -> copy.navChat
        MainTab.CREATE -> copy.navCreate
        MainTab.VOICE -> copy.navVoice
        MainTab.PROFILE -> copy.navProfile
    }

    SmartAITheme(themeMode = themeMode) {
        if (showAdminDashboard && isAdmin) {
            val adminUsersState by viewModel.adminUsersState.collectAsStateWithLifecycle()
            val adminLogsState by viewModel.adminLogsState.collectAsStateWithLifecycle()
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    AdminDashboardScreen(
                        appConfig = appConfig,
                        usersState = adminUsersState,
                        logsState = adminLogsState,
                        onBack = { showAdminDashboard = false },
                        onUpdateUser = viewModel::adminUpdateUser,
                        onSaveConfig = viewModel::adminSaveConfig
                    )
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tabLabel(tab)
                                            )
                                        },
                                        label = { Text(tabLabel(tab), maxLines = 1) },
                                        modifier = Modifier.testTag("nav_tab_${tab.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tabLabel(tab)
                                            )
                                        },
                                        label = { Text(tabLabel(tab), maxLines = 1) },
                                        modifier = Modifier.testTag("nav_rail_${tab.route}")
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            if (viewModel.isGuest && !isGuestExpired) {
                                GuestTimerBanner(
                                    guestId = viewModel.currentUserId,
                                    remainingMillis = guestRemainingMillis,
                                    onSignInClick = launchGoogleUpgrade
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                if (isGuestExpired) {
                                    GuestExpiredLockOverlay(
                                        guestId = viewModel.currentUserId,
                                        isSigningIn = isUpgradingWithGoogle,
                                        errorMessage = upgradeErrorMessage,
                                        onSignInWithGoogle = launchGoogleUpgrade,
                                        onExitToLogin = onExitGuest
                                    )
                                } else if (appConfig.maintenanceMode && !isAdmin && currentTab != MainTab.PROFILE) {
                                    MaintenanceOverlayCard()
                                } else {
                                when (currentTab) {
                                    MainTab.HOME -> HomeScreen(
                                        userProfile = profile,
                                        appLanguage = appLanguage,
                                        appConfig = appConfig,
                                        conversationsState = conversationsState,
                                        onLanguageSelected = viewModel::setLanguage,
                                        onAskPrompt = { prompt, mode ->
                                            viewModel.startNewChat(mode)
                                            currentTab = MainTab.CHAT
                                            viewModel.sendChatMessage(prompt)
                                        },
                                        onOpenVoice = { currentTab = MainTab.VOICE },
                                        onOpenImageStudio = { initialPrompt ->
                                            pendingImagePrompt = initialPrompt
                                            currentTab = MainTab.CREATE
                                        },
                                        onOpenMathSolver = {
                                            viewModel.startNewChat(ChatMode.MATH)
                                            currentTab = MainTab.CHAT
                                        },
                                        onOpenGuide = {
                                            viewModel.startNewChat(ChatMode.GUIDE)
                                            currentTab = MainTab.CHAT
                                        },
                                        onOpenConversation = { convId ->
                                            viewModel.selectConversation(convId)
                                            currentTab = MainTab.CHAT
                                        }
                                    )

                                    MainTab.CHAT -> ChatScreen(
                                        appLanguage = appLanguage,
                                        textTalkLanguage = textTalkLanguage,
                                        chatMode = chatMode,
                                        highThinkingEnabled = highThinkingEnabled,
                                        searchGroundingEnabled = searchGroundingEnabled,
                                        conversationsState = conversationsState,
                                        activeConversationId = activeConversationId,
                                        messagesState = messagesState,
                                        streamingState = chatStreaming,
                                        speakingMessageId = speakingMessageId,
                                        ttsError = ttsError,
                                        onClearTtsError = viewModel::clearTtsError,
                                        onLanguageSelected = viewModel::setLanguage,
                                        onTextTalkLanguageSelected = viewModel::setTextTalkLanguage,
                                        onModeSelected = viewModel::setChatMode,
                                        onToggleHighThinking = viewModel::toggleHighThinking,
                                        onToggleSearchGrounding = viewModel::toggleSearchGrounding,
                                        onSelectConversation = viewModel::selectConversation,
                                        onNewChat = { viewModel.startNewChat(chatMode) },
                                        onDeleteConversation = viewModel::deleteConversation,
                                        onSendMessage = viewModel::sendChatMessage,
                                        onRegenerate = viewModel::regenerateLastResponse,
                                        onEditMessage = viewModel::editMessageText,
                                        onRateMessage = viewModel::rateMessage,
                                        onSpeakMessage = viewModel::speakMessage
                                    )

                                    MainTab.CREATE -> CreateImageScreen(
                                        appLanguage = appLanguage,
                                        initialPrompt = pendingImagePrompt,
                                        imageGenState = imageGenState,
                                        savedImagesState = savedImagesState,
                                        onClearInitialPrompt = { pendingImagePrompt = null },
                                        onGenerateOrEdit = { prompt, style, quality, ratio, ratioLabel, bmp ->
                                            viewModel.generateOrEditImage(
                                                context = context,
                                                prompt = prompt,
                                                style = style,
                                                quality = quality,
                                                aspectRatio = ratio,
                                                aspectRatioLabel = ratioLabel,
                                                sourceBitmap = bmp
                                            )
                                        },
                                        onDeleteSavedImage = viewModel::deleteSavedImage
                                    )

                                    MainTab.VOICE -> VoiceScreen(
                                        appLanguage = appLanguage,
                                        textTalkLanguage = textTalkLanguage,
                                        voiceOption = voiceOption,
                                        talkStyle = humanTalkStyle,
                                        handsFreeMode = handsFreeMode,
                                        voiceState = voiceState,
                                        isMuted = voiceMuted,
                                        callSeconds = voiceCallSeconds,
                                        transcripts = voiceTranscripts,
                                        onLanguageSelected = viewModel::setLanguage,
                                        onTextTalkLanguageSelected = viewModel::setTextTalkLanguage,
                                        onVoiceOptionSelected = viewModel::setVoiceOption,
                                        onTalkStyleSelected = viewModel::setHumanTalkStyle,
                                        onHandsFreeChanged = viewModel::setHandsFreeMode,
                                        onStartVoice = viewModel::startVoiceConversation,
                                        onSendVoiceNote = viewModel::sendVoiceTextMessage,
                                        onToggleMute = viewModel::toggleVoiceMute,
                                        onTogglePause = viewModel::toggleVoicePause,
                                        onStopVoice = viewModel::stopVoiceConversation,
                                        onSaveTranscript = {
                                            viewModel.saveVoiceTranscriptToChat {
                                                currentTab = MainTab.CHAT
                                            }
                                        },
                                        onClearTranscript = viewModel::clearVoiceTranscripts
                                    )

                                    MainTab.PROFILE -> ProfileScreen(
                                        isGuest = viewModel.isGuest,
                                        guestRemainingMillis = guestRemainingMillis,
                                        userProfileState = userProfileState,
                                        appConfig = appConfig,
                                        themeMode = themeMode,
                                        appLanguage = appLanguage,
                                        voiceOption = voiceOption,
                                        onThemeModeSelected = viewModel::setThemeMode,
                                        onLanguageSelected = viewModel::setLanguage,
                                        onVoiceOptionSelected = viewModel::setVoiceOption,
                                        onOpenAdminDashboard = { showAdminDashboard = true },
                                        onSubmitFeedback = viewModel::submitFeedback,
                                        onUpgradeWithGoogle = launchGoogleUpgrade,
                                        onExitGuest = onExitGuest,
                                        onSignOut = {
                                            GoogleAuthHelper.signOut(credentialManager, scope)
                                        },
                                        onDeleteAccount = {
                                            viewModel.deleteAccountData {
                                                GoogleAuthHelper.signOut(credentialManager, scope)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}
