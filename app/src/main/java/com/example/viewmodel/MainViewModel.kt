package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.FirestoreRepository
import com.example.data.GeminiAiRepository
import com.example.data.PreferencesRepository
import com.example.model.AppConfig
import com.example.model.AppLanguage
import com.example.model.ChatMessage
import com.example.model.ChatMode
import com.example.model.Conversation
import com.example.model.HumanTalkStyle
import com.example.model.ImageQualityOption
import com.example.model.ImageStyleOption
import com.example.model.SavedImage
import com.example.model.SystemLog
import com.example.model.ThemeMode
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.model.WorldTalkLanguages
import com.example.util.ImageUtils
import com.example.util.PcmAudioPlayer
import com.google.firebase.Timestamp
import com.google.firebase.Firebase
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.LiveAudioConversationConfig
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface ImageGenUiState {
    data object Idle : ImageGenUiState
    data object Loading : ImageGenUiState
    data class Success(
        val bitmap: Bitmap,
        val prompt: String,
        val style: ImageStyleOption,
        val quality: ImageQualityOption,
        val aspectRatioLabel: String,
        val modelUsed: String
    ) : ImageGenUiState
    data class Error(val message: String) : ImageGenUiState
}

sealed interface VoiceSessionUiState {
    data object Idle : VoiceSessionUiState
    data object Connecting : VoiceSessionUiState
    data object Active : VoiceSessionUiState
    data object Paused : VoiceSessionUiState
    data class Error(val message: String) : VoiceSessionUiState
}

data class VoiceTranscriptLine(
    val id: String = UUID.randomUUID().toString(),
    val speaker: String, // "You" | "SmartAI"
    val text: String
)

data class ChatStreamingState(
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val streamingThoughts: String = "",
    val modelUsed: String = "",
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class, PublicPreviewAPI::class)
class MainViewModel(
    val currentUserId: String,
    private val guestStartedAtMillis: Long = 0L,
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: GeminiAiRepository,
    private val prefsRepo: PreferencesRepository
) : ViewModel() {

    companion object {
        private const val TAG = "MainViewModel"
        private const val STOP_TIMEOUT_MS = 5000L
        const val GUEST_MAX_REQUESTS = 20L

        fun provideFactory(
            currentUserId: String,
            guestStartedAtMillis: Long = 0L
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                MainViewModel(
                    currentUserId = currentUserId,
                    guestStartedAtMillis = guestStartedAtMillis,
                    firestoreRepo = FirestoreRepository(db),
                    aiRepo = GeminiAiRepository(),
                    prefsRepo = PreferencesRepository(app)
                )
            }
        }
    }

    val isGuest: Boolean = currentUserId.startsWith("guest_")

    private val audioPlayer = PcmAudioPlayer()
    private var activeLiveSession: LiveSession? = null
    private var chatStreamJob: Job? = null
    private var ttsJob: Job? = null
    private var voiceDurationJob: Job? = null

    private val _guestRemainingMillis = MutableStateFlow(
        if (isGuest) PreferencesRepository.remainingMillis(guestStartedAtMillis) else PreferencesRepository.GUEST_TRIAL_DURATION_MS
    )
    val guestRemainingMillis: StateFlow<Long> = _guestRemainingMillis.asStateFlow()

    val isGuestExpired: StateFlow<Boolean> = _guestRemainingMillis
        .map { isGuest && it <= 0L }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            isGuest && PreferencesRepository.remainingMillis(guestStartedAtMillis) <= 0L
        )

    private val _guestUsageCount = MutableStateFlow(0L)
    val guestUsageCount: StateFlow<Long> = _guestUsageCount.asStateFlow()

    private val _guestConversations = MutableStateFlow<List<Conversation>>(emptyList())
    private val _guestMessages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val _guestSavedImages = MutableStateFlow<List<SavedImage>>(emptyList())

    init {
        if (!isGuest) {
            Firebase.auth.currentUser?.let { user ->
                if (user.uid == currentUserId) {
                    viewModelScope.launch {
                        firestoreRepo.ensureUserProfileAndConfig(user)
                    }
                }
            }
        } else {
            viewModelScope.launch {
                while (isActive) {
                    val rem = PreferencesRepository.remainingMillis(guestStartedAtMillis)
                    _guestRemainingMillis.value = rem
                    if (rem <= 0L) {
                        stopVoiceConversation()
                        stopSpeaking()
                        break
                    }
                    delay(1000L)
                }
            }
        }
    }

    val themeMode: StateFlow<ThemeMode> = prefsRepo.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ThemeMode.DARK)

    val appLanguage: StateFlow<AppLanguage> = prefsRepo.language
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppLanguage.AUTO)

    val voiceOption: StateFlow<VoiceOption> = prefsRepo.voiceOption
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), VoiceOption.FEMALE)

    val handsFreeMode: StateFlow<Boolean> = prefsRepo.handsFreeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val textTalkLanguage: StateFlow<String> = prefsRepo.textTalkLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), WorldTalkLanguages.AUTO_ALL)

    val userProfileState: StateFlow<UiState<UserProfile?>> = if (isGuest) {
        combine(_guestUsageCount, appLanguage, voiceOption) { usage, lang, voice ->
            UiState.Success<UserProfile?>(
                UserProfile(
                    id = currentUserId,
                    userId = currentUserId,
                    displayName = "Guest ($currentUserId)",
                    email = "Temporary 30-Min Guest Access",
                    role = "guest",
                    plan = "guest_30m",
                    status = "active",
                    preferredLanguage = lang.code,
                    preferredVoice = voice.id,
                    dailyUsageCount = usage
                )
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    } else {
        firestoreRepo.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Failed to load profile"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    val appConfig: StateFlow<AppConfig> = if (isGuest) {
        MutableStateFlow(AppConfig(freeDailyLimit = GUEST_MAX_REQUESTS)).asStateFlow()
    } else {
        firestoreRepo.observeAppConfig()
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(AppConfig())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppConfig())
    }

    val conversationsState: StateFlow<UiState<List<Conversation>>> = if (isGuest) {
        _guestConversations
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
        firestoreRepo.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Failed to load conversations"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        _activeConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else if (isGuest) {
                _guestMessages.map { map -> UiState.Success(map[convId].orEmpty()) }
            } else {
                firestoreRepo.observeMessages(currentUserId, convId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(UiState.Error((fsErr ?: error).message ?: "Failed to load messages"))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    val savedImagesState: StateFlow<UiState<List<SavedImage>>> = if (isGuest) {
        _guestSavedImages
            .map<List<SavedImage>, UiState<List<SavedImage>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
        firestoreRepo.observeSavedImages(currentUserId)
            .map<List<SavedImage>, UiState<List<SavedImage>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Failed to load saved gallery"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    private val _chatMode = MutableStateFlow(ChatMode.CHAT)
    val chatMode: StateFlow<ChatMode> = _chatMode.asStateFlow()

    private val _highThinkingEnabled = MutableStateFlow(false)
    val highThinkingEnabled: StateFlow<Boolean> = _highThinkingEnabled.asStateFlow()

    private val _searchGroundingEnabled = MutableStateFlow(true)
    val searchGroundingEnabled: StateFlow<Boolean> = _searchGroundingEnabled.asStateFlow()

    private val _chatStreaming = MutableStateFlow(ChatStreamingState())
    val chatStreaming: StateFlow<ChatStreamingState> = _chatStreaming.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _ttsError = MutableStateFlow<String?>(null)
    val ttsError: StateFlow<String?> = _ttsError.asStateFlow()

    private val _imageGenState = MutableStateFlow<ImageGenUiState>(ImageGenUiState.Idle)
    val imageGenState: StateFlow<ImageGenUiState> = _imageGenState.asStateFlow()

    private val _voiceState = MutableStateFlow<VoiceSessionUiState>(VoiceSessionUiState.Idle)
    val voiceState: StateFlow<VoiceSessionUiState> = _voiceState.asStateFlow()

    private val _voiceMuted = MutableStateFlow(false)
    val voiceMuted: StateFlow<Boolean> = _voiceMuted.asStateFlow()

    private val _humanTalkStyle = MutableStateFlow(HumanTalkStyle.FRIENDLY)
    val humanTalkStyle: StateFlow<HumanTalkStyle> = _humanTalkStyle.asStateFlow()

    private val _voiceCallSeconds = MutableStateFlow(0L)
    val voiceCallSeconds: StateFlow<Long> = _voiceCallSeconds.asStateFlow()

    private val _voiceTranscripts = MutableStateFlow<List<VoiceTranscriptLine>>(emptyList())
    val voiceTranscripts: StateFlow<List<VoiceTranscriptLine>> = _voiceTranscripts.asStateFlow()

    // Admin Flows (only collected when AdminDashboardScreen is active and never in Guest mode)
    val adminUsersState: StateFlow<UiState<List<UserProfile>>> = if (isGuest) {
        MutableStateFlow<UiState<List<UserProfile>>>(UiState.Error("Admin access requires Google Sign-In")).asStateFlow()
    } else {
        firestoreRepo.observeAllUsers()
            .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Admin access required"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    val adminLogsState: StateFlow<UiState<List<SystemLog>>> = if (isGuest) {
        MutableStateFlow<UiState<List<SystemLog>>>(UiState.Error("Admin access requires Google Sign-In")).asStateFlow()
    } else {
        firestoreRepo.observeErrorLogs()
            .map<List<SystemLog>, UiState<List<SystemLog>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Admin access required"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun clearTtsError() {
        _ttsError.value = null
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setLanguage(language)
            if (!isGuest) {
                firestoreRepo.updateUserPreferences(currentUserId, language.code, voiceOption.value.id)
            }
        }
    }

    fun setVoiceOption(voice: VoiceOption) {
        viewModelScope.launch {
            prefsRepo.setVoiceOption(voice)
            if (!isGuest) {
                firestoreRepo.updateUserPreferences(currentUserId, appLanguage.value.code, voice.id)
            }
        }
    }

    fun setHandsFreeMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHandsFreeMode(enabled) }
    }

    fun setTextTalkLanguage(languageName: String) {
        viewModelScope.launch { prefsRepo.setTextTalkLanguage(languageName) }
    }

    fun setChatMode(mode: ChatMode) {
        _chatMode.value = mode
        if (mode == ChatMode.MATH) {
            _highThinkingEnabled.value = true
        }
    }

    fun toggleHighThinking(enabled: Boolean) {
        _highThinkingEnabled.value = enabled
    }

    fun toggleSearchGrounding(enabled: Boolean) {
        _searchGroundingEnabled.value = enabled
    }

    fun selectConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
        _chatStreaming.value = ChatStreamingState()
    }

    fun startNewChat(mode: ChatMode = ChatMode.CHAT) {
        _activeConversationId.value = null
        _chatMode.value = mode
        _highThinkingEnabled.value = (mode == ChatMode.MATH)
        _chatStreaming.value = ChatStreamingState()
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                _activeConversationId.value = null
            }
            if (isGuest) {
                _guestConversations.value = _guestConversations.value.filterNot { it.id == conversationId }
                _guestMessages.value = _guestMessages.value - conversationId
            } else {
                firestoreRepo.deleteConversation(conversationId)
            }
        }
    }

    private fun checkGuestAccessError(): String? {
        if (!isGuest) return null
        if (_guestRemainingMillis.value <= 0L) {
            return "30-minute Guest access expired. Sign in with Google to continue."
        }
        if (_guestUsageCount.value >= GUEST_MAX_REQUESTS) {
            return "Guest limit ($GUEST_MAX_REQUESTS requests) reached. Sign in with Google for higher quota."
        }
        return null
    }

    fun sendChatMessage(
        prompt: String,
        attachedImage: Bitmap? = null
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank() && attachedImage == null) return
        val effectivePrompt = cleanPrompt.ifBlank { "Please analyze this image and explain it clearly." }

        checkGuestAccessError()?.let { guestErr ->
            _chatStreaming.value = ChatStreamingState(errorMessage = guestErr)
            return
        }

        val config = appConfig.value
        val profile = (userProfileState.value as? UiState.Success)?.data
        if (profile?.status == "blocked") {
            _chatStreaming.value = ChatStreamingState(
                errorMessage = "Your account is currently suspended by an administrator."
            )
            return
        }
        val limit = if (isGuest) GUEST_MAX_REQUESTS else if (profile?.plan == "premium") config.premiumDailyLimit else config.freeDailyLimit
        val used = if (isGuest) _guestUsageCount.value else (profile?.dailyUsageCount ?: 0L)
        if (used >= limit) {
            _chatStreaming.value = ChatStreamingState(
                errorMessage = "Usage limit ($limit requests) reached. Sign in or upgrade to continue."
            )
            return
        }

        if (_chatMode.value == ChatMode.MATH && !config.mathSolverEnabled) {
            _chatStreaming.value = ChatStreamingState(errorMessage = "Math Solver is temporarily disabled by Admin.")
            return
        }
        if (_chatMode.value != ChatMode.MATH && !config.chatEnabled) {
            _chatStreaming.value = ChatStreamingState(errorMessage = "AI Chat is temporarily disabled by Admin.")
            return
        }

        chatStreamJob?.cancel()
        chatStreamJob = viewModelScope.launch {
            val lang = appLanguage.value
            val mode = _chatMode.value
            val existingMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()

            var convId = _activeConversationId.value
            if (convId == null) {
                if (isGuest) {
                    val newConvId = "gconv_${UUID.randomUUID().toString().take(8)}"
                    val now = Timestamp.now()
                    val conv = Conversation(
                        id = newConvId,
                        userId = currentUserId,
                        title = effectivePrompt.take(48),
                        mode = mode.key,
                        language = lang.code,
                        lastMessagePreview = "",
                        messageCount = 0L,
                        createdAt = now,
                        updatedAt = now
                    )
                    _guestConversations.value = listOf(conv) + _guestConversations.value
                    convId = newConvId
                    _activeConversationId.value = newConvId

                    launch {
                        val smartTitle = aiRepo.generateQuickTitle(effectivePrompt)
                        _guestConversations.value = _guestConversations.value.map {
                            if (it.id == newConvId) it.copy(title = smartTitle) else it
                        }
                    }
                } else {
                    val created = firestoreRepo.createConversation(
                        title = effectivePrompt.take(48),
                        mode = mode.key,
                        language = lang.code
                    )
                    convId = created.getOrNull()
                    if (convId == null) {
                        _chatStreaming.value = ChatStreamingState(
                            errorMessage = created.exceptionOrNull()?.localizedMessage ?: "Failed to create conversation."
                        )
                        return@launch
                    }
                    _activeConversationId.value = convId

                    // Generate a crisp short title in background via fast model
                    launch {
                        val smartTitle = aiRepo.generateQuickTitle(effectivePrompt)
                        firestoreRepo.updateConversationMeta(convId, title = smartTitle)
                    }
                }
            }

            if (isGuest) {
                val userMsg = ChatMessage(
                    id = "gmsg_${UUID.randomUUID().toString().take(8)}",
                    userId = currentUserId,
                    role = "user",
                    text = effectivePrompt,
                    hasImage = attachedImage != null,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
                val currentList = _guestMessages.value[convId].orEmpty()
                _guestMessages.value = _guestMessages.value + (convId to (currentList + userMsg))
                _guestUsageCount.value = _guestUsageCount.value + 1L
            } else {
                firestoreRepo.addMessage(
                    conversationId = convId,
                    role = "user",
                    text = effectivePrompt,
                    hasImage = attachedImage != null
                )
                firestoreRepo.incrementDailyUsage(currentUserId)
            }

            _chatStreaming.value = ChatStreamingState(isStreaming = true)

            try {
                var finalUpdateText = ""
                var finalThoughts = ""
                var finalSources = emptyList<String>()
                var finalModel = config.defaultChatModel

                aiRepo.streamChatResponse(
                    prompt = effectivePrompt,
                    history = existingMessages,
                    attachedImage = attachedImage,
                    language = lang,
                    mode = mode,
                    useHighThinking = _highThinkingEnabled.value && config.highThinkingEnabled,
                    useSearchGrounding = _searchGroundingEnabled.value && config.searchGroundingEnabled,
                    preferredChatModel = config.defaultChatModel,
                    textTalkLanguage = textTalkLanguage.value
                ).collect { update ->
                    finalUpdateText = update.accumulatedText
                    finalThoughts = update.accumulatedThoughts
                    finalSources = update.searchSources
                    finalModel = update.modelUsed
                    _chatStreaming.value = ChatStreamingState(
                        isStreaming = true,
                        streamingText = finalUpdateText,
                        streamingThoughts = finalThoughts,
                        modelUsed = finalModel
                    )
                }

                if (finalUpdateText.isBlank()) {
                    _chatStreaming.value = ChatStreamingState(
                        errorMessage = "Model returned an empty response. Please try again."
                    )
                } else {
                    if (isGuest) {
                        val modelMsg = ChatMessage(
                            id = "gmsg_${UUID.randomUUID().toString().take(8)}",
                            userId = currentUserId,
                            role = "model",
                            text = finalUpdateText,
                            hasImage = false,
                            thoughtSummary = finalThoughts.ifBlank { null },
                            modelUsed = finalModel,
                            searchSources = finalSources.ifEmpty { null },
                            createdAt = Timestamp.now(),
                            updatedAt = Timestamp.now()
                        )
                        val currentList = _guestMessages.value[convId].orEmpty()
                        _guestMessages.value = _guestMessages.value + (convId to (currentList + modelMsg))
                        _guestConversations.value = _guestConversations.value.map {
                            if (it.id == convId) {
                                it.copy(
                                    lastMessagePreview = finalUpdateText.take(180),
                                    messageCount = it.messageCount + 2L,
                                    updatedAt = Timestamp.now()
                                )
                            } else it
                        }
                    } else {
                        firestoreRepo.addMessage(
                            conversationId = convId,
                            role = "model",
                            text = finalUpdateText,
                            hasImage = false,
                            thoughtSummary = finalThoughts.ifBlank { null },
                            modelUsed = finalModel,
                            searchSources = finalSources.ifEmpty { null }
                        )
                        firestoreRepo.updateConversationMeta(
                            conversationId = convId,
                            preview = finalUpdateText.take(180),
                            incrementMessageCountBy = 2L
                        )
                    }
                    _chatStreaming.value = ChatStreamingState()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI chat streaming failed", e)
                val msg = e.localizedMessage ?: "Failed to generate AI response."
                _chatStreaming.value = ChatStreamingState(errorMessage = msg)
                if (!isGuest) {
                    firestoreRepo.logSystemEvent("ai_error", msg, 0L, "ChatScreen")
                }
            }
        }
    }

    fun regenerateLastResponse() {
        val messages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val lastUserMsg = messages.lastOrNull { it.role == "user" } ?: return
        sendChatMessage(lastUserMsg.text, attachedImage = null)
    }

    fun editMessageText(conversationId: String, messageId: String, newText: String) {
        viewModelScope.launch {
            if (isGuest) {
                val list = _guestMessages.value[conversationId].orEmpty().map {
                    if (it.id == messageId) it.copy(text = newText) else it
                }
                _guestMessages.value = _guestMessages.value + (conversationId to list)
            } else {
                firestoreRepo.updateMessage(conversationId, messageId, text = newText)
            }
        }
    }

    fun rateMessage(conversationId: String, messageId: String, rating: Long) {
        viewModelScope.launch {
            if (isGuest) {
                val list = _guestMessages.value[conversationId].orEmpty().map {
                    if (it.id == messageId) it.copy(rating = rating) else it
                }
                _guestMessages.value = _guestMessages.value + (conversationId to list)
            } else {
                firestoreRepo.updateMessage(conversationId, messageId, rating = rating)
            }
        }
    }

    fun speakMessage(messageId: String, text: String) {
        if (_speakingMessageId.value == messageId) {
            stopSpeaking()
            return
        }
        checkGuestAccessError()?.let { guestErr ->
            _ttsError.value = guestErr
            return
        }
        ttsJob?.cancel()
        audioPlayer.stop()
        _ttsError.value = null
        _speakingMessageId.value = messageId

        ttsJob = viewModelScope.launch {
            try {
                val pcm = aiRepo.synthesizeSpeechPcm(
                    text = text,
                    voice = voiceOption.value,
                    language = appLanguage.value
                )
                audioPlayer.playPcm24kMono(pcm) {
                    _speakingMessageId.value = null
                }
            } catch (e: CancellationException) {
                _speakingMessageId.value = null
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "TTS playback failed", e)
                _speakingMessageId.value = null
                _ttsError.value = e.localizedMessage ?: "Text-to-speech failed."
            }
        }
    }

    fun stopSpeaking() {
        ttsJob?.cancel()
        audioPlayer.stop()
        _speakingMessageId.value = null
    }

    // --- IMAGE STUDIO ---

    fun generateOrEditImage(
        context: Context,
        prompt: String,
        style: ImageStyleOption,
        quality: ImageQualityOption,
        aspectRatio: AspectRatio,
        aspectRatioLabel: String,
        sourceBitmap: Bitmap? = null
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return
        checkGuestAccessError()?.let { guestErr ->
            _imageGenState.value = ImageGenUiState.Error(guestErr)
            return
        }
        val config = appConfig.value
        if (!config.imageGenEnabled) {
            _imageGenState.value = ImageGenUiState.Error("Image generation is temporarily disabled by Admin.")
            return
        }
        val profile = (userProfileState.value as? UiState.Success)?.data
        if (profile?.status == "blocked") {
            _imageGenState.value = ImageGenUiState.Error("Your account is currently suspended.")
            return
        }

        viewModelScope.launch {
            _imageGenState.value = ImageGenUiState.Loading
            try {
                val (bitmap, modelUsed) = aiRepo.generateOrEditImage(
                    prompt = cleanPrompt,
                    style = style,
                    quality = quality,
                    aspectRatio = aspectRatio,
                    sourceBitmap = sourceBitmap
                )
                val fileName = "smartai_${System.currentTimeMillis()}"
                val localPath = ImageUtils.saveBitmapToAppStorage(context, bitmap, fileName)
                val thumbBase64 = ImageUtils.encodeThumbnailBase64(bitmap)

                if (isGuest) {
                    val saved = SavedImage(
                        id = "gimg_${UUID.randomUUID().toString().take(8)}",
                        userId = currentUserId,
                        prompt = cleanPrompt,
                        style = style.label,
                        quality = quality.label,
                        aspectRatio = aspectRatioLabel,
                        modelUsed = modelUsed,
                        localPath = localPath,
                        thumbnailBase64 = thumbBase64,
                        createdAt = Timestamp.now(),
                        updatedAt = Timestamp.now()
                    )
                    _guestSavedImages.value = listOf(saved) + _guestSavedImages.value
                    _guestUsageCount.value = _guestUsageCount.value + 1L
                } else {
                    firestoreRepo.saveGeneratedImage(
                        prompt = cleanPrompt,
                        style = style.label,
                        quality = quality.label,
                        aspectRatio = aspectRatioLabel,
                        modelUsed = modelUsed,
                        localPath = localPath,
                        thumbnailBase64 = thumbBase64
                    )
                    firestoreRepo.incrementDailyUsage(currentUserId)
                }

                _imageGenState.value = ImageGenUiState.Success(
                    bitmap = bitmap,
                    prompt = cleanPrompt,
                    style = style,
                    quality = quality,
                    aspectRatioLabel = aspectRatioLabel,
                    modelUsed = modelUsed
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                val msg = e.localizedMessage ?: "Image generation failed."
                _imageGenState.value = ImageGenUiState.Error(msg)
                if (!isGuest) {
                    firestoreRepo.logSystemEvent("ai_error", msg, 0L, "CreateImageScreen")
                }
            }
        }
    }

    fun deleteSavedImage(imageId: String) {
        viewModelScope.launch {
            if (isGuest) {
                _guestSavedImages.value = _guestSavedImages.value.filterNot { it.id == imageId }
            } else {
                firestoreRepo.deleteSavedImage(imageId)
            }
        }
    }

    // --- LIVE HUMAN TALK CONVERSATION ---

    fun setHumanTalkStyle(style: HumanTalkStyle) {
        _humanTalkStyle.value = style
    }

    fun clearVoiceTranscripts() {
        _voiceTranscripts.value = emptyList()
    }

    fun startVoiceConversation(initialTopic: String? = null) {
        checkGuestAccessError()?.let { guestErr ->
            _voiceState.value = VoiceSessionUiState.Error(guestErr)
            return
        }
        val config = appConfig.value
        if (!config.voiceEnabled) {
            _voiceState.value = VoiceSessionUiState.Error("Voice conversation is disabled by Admin.")
            return
        }
        val profile = (userProfileState.value as? UiState.Success)?.data
        if (profile?.status == "blocked") {
            _voiceState.value = VoiceSessionUiState.Error("Your account is currently suspended.")
            return
        }

        stopVoiceConversation()
        _voiceState.value = VoiceSessionUiState.Connecting
        _voiceMuted.value = false
        _voiceCallSeconds.value = 0L

        viewModelScope.launch {
            try {
                val session = aiRepo.connectLiveSession(
                    voice = voiceOption.value,
                    language = appLanguage.value,
                    handsFree = handsFreeMode.value,
                    talkStyle = _humanTalkStyle.value,
                    initialTopic = initialTopic,
                    textTalkLanguage = textTalkLanguage.value
                )
                activeLiveSession = session
                _voiceState.value = VoiceSessionUiState.Active
                voiceDurationJob?.cancel()
                voiceDurationJob = launch {
                    while (isActive) {
                        delay(1000L)
                        if (_voiceState.value == VoiceSessionUiState.Active) {
                            _voiceCallSeconds.value = _voiceCallSeconds.value + 1L
                        }
                    }
                }
                if (isGuest) {
                    _guestUsageCount.value = _guestUsageCount.value + 1L
                } else {
                    firestoreRepo.incrementDailyUsage(currentUserId)
                }

                val liveConfig = LiveAudioConversationConfig.Builder()
                    .setEnableInterruptions(true)
                    .setTranscriptHandler { input, output ->
                        val inText = input?.text?.trim()
                        val outText = output?.text?.trim()
                        if (!inText.isNullOrBlank()) {
                            appendVoiceTranscript("You", inText)
                        }
                        if (!outText.isNullOrBlank()) {
                            appendVoiceTranscript("SmartAI", outText)
                        }
                    }
                    .build()
                session.startAudioConversation(liveConfig)

                initialTopic?.trim()?.takeIf { it.isNotBlank() }?.let { topic ->
                    appendVoiceTranscript("You", topic)
                    session.send(topic)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live voice connection failed", e)
                val msg = e.localizedMessage ?: "Could not start Human Talk session."
                _voiceState.value = VoiceSessionUiState.Error(msg)
                if (!isGuest) {
                    firestoreRepo.logSystemEvent("ai_error", msg, 0L, "VoiceScreen")
                }
            }
        }
    }

    fun sendVoiceTextMessage(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        checkGuestAccessError()?.let { guestErr ->
            _voiceState.value = VoiceSessionUiState.Error(guestErr)
            return
        }
        val session = activeLiveSession
        if (session == null || (_voiceState.value != VoiceSessionUiState.Active && _voiceState.value != VoiceSessionUiState.Paused)) {
            startVoiceConversation(initialTopic = clean)
            return
        }
        viewModelScope.launch {
            try {
                appendVoiceTranscript("You", clean)
                session.send(clean)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to send note to AI."
            }
        }
    }

    fun saveVoiceTranscriptToChat(onSaved: (String) -> Unit = {}) {
        val lines = _voiceTranscripts.value
        if (lines.isEmpty()) {
            _statusBanner.value = "Start a Human Talk first before saving."
            return
        }
        viewModelScope.launch {
            val title = "Human Talk: ${lines.first().text.take(36)}"
            val transcriptText = lines.joinToString("\n\n") { "**${it.speaker}:** ${it.text}" }
            if (isGuest) {
                val newConvId = "gconv_${UUID.randomUUID().toString().take(8)}"
                val now = Timestamp.now()
                val conv = Conversation(
                    id = newConvId,
                    userId = currentUserId,
                    title = title,
                    mode = ChatMode.HUMAN_TALK.key,
                    language = appLanguage.value.code,
                    lastMessagePreview = lines.last().text.take(180),
                    messageCount = 1L,
                    createdAt = now,
                    updatedAt = now
                )
                val msg = ChatMessage(
                    id = "gmsg_${UUID.randomUUID().toString().take(8)}",
                    userId = currentUserId,
                    role = "model",
                    text = transcriptText,
                    modelUsed = GeminiAiRepository.MODEL_LIVE,
                    createdAt = now,
                    updatedAt = now
                )
                _guestConversations.value = listOf(conv) + _guestConversations.value
                _guestMessages.value = _guestMessages.value + (newConvId to listOf(msg))
                _activeConversationId.value = newConvId
                _statusBanner.value = "Human Talk saved to local session chats!"
                onSaved(newConvId)
            } else {
                val created = firestoreRepo.createConversation(
                    title = title,
                    mode = ChatMode.HUMAN_TALK.key,
                    language = appLanguage.value.code
                )
                val convId = created.getOrNull()
                if (convId != null) {
                    firestoreRepo.addMessage(
                        conversationId = convId,
                        role = "model",
                        text = transcriptText,
                        modelUsed = GeminiAiRepository.MODEL_LIVE
                    )
                    firestoreRepo.updateConversationMeta(
                        conversationId = convId,
                        preview = lines.last().text.take(180),
                        incrementMessageCountBy = 1L
                    )
                    _activeConversationId.value = convId
                    _statusBanner.value = "Human Talk saved to Chat History!"
                    onSaved(convId)
                } else {
                    _statusBanner.value = created.exceptionOrNull()?.localizedMessage ?: "Failed to save transcript."
                }
            }
        }
    }

    private fun appendVoiceTranscript(speaker: String, chunk: String) {
        val current = _voiceTranscripts.value.toMutableList()
        val last = current.lastOrNull()
        if (last != null && last.speaker == speaker) {
            current[current.lastIndex] = last.copy(text = "${last.text} $chunk".trim())
        } else {
            current.add(VoiceTranscriptLine(speaker = speaker, text = chunk))
        }
        _voiceTranscripts.value = current.takeLast(40)
    }

    fun toggleVoiceMute() {
        val next = !_voiceMuted.value
        _voiceMuted.value = next
        viewModelScope.launch {
            try {
                if (next) {
                    activeLiveSession?.stopAudioConversation()
                } else if (_voiceState.value == VoiceSessionUiState.Active) {
                    val liveConfig = LiveAudioConversationConfig.Builder()
                        .setEnableInterruptions(true)
                        .setTranscriptHandler { input, output ->
                            input?.text?.trim()?.takeIf { it.isNotBlank() }?.let { appendVoiceTranscript("You", it) }
                            output?.text?.trim()?.takeIf { it.isNotBlank() }?.let { appendVoiceTranscript("SmartAI", it) }
                        }
                        .build()
                    activeLiveSession?.startAudioConversation(liveConfig)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun toggleVoicePause() {
        val current = _voiceState.value
        viewModelScope.launch {
            try {
                if (current == VoiceSessionUiState.Active) {
                    activeLiveSession?.stopAudioConversation()
                    _voiceState.value = VoiceSessionUiState.Paused
                } else if (current == VoiceSessionUiState.Paused) {
                    _voiceState.value = VoiceSessionUiState.Active
                    _voiceMuted.value = false
                    val liveConfig = LiveAudioConversationConfig.Builder()
                        .setEnableInterruptions(true)
                        .setTranscriptHandler { input, output ->
                            input?.text?.trim()?.takeIf { it.isNotBlank() }?.let { appendVoiceTranscript("You", it) }
                            output?.text?.trim()?.takeIf { it.isNotBlank() }?.let { appendVoiceTranscript("SmartAI", it) }
                        }
                        .build()
                    activeLiveSession?.startAudioConversation(liveConfig)
                }
            } catch (e: Exception) {
                _voiceState.value = VoiceSessionUiState.Error(e.localizedMessage ?: "Voice resume failed.")
            }
        }
    }

    fun stopVoiceConversation() {
        voiceDurationJob?.cancel()
        voiceDurationJob = null
        viewModelScope.launch {
            try {
                activeLiveSession?.stopAudioConversation()
                activeLiveSession?.close()
            } catch (_: Exception) {
            } finally {
                activeLiveSession = null
                _voiceMuted.value = false
                if (_voiceState.value !is VoiceSessionUiState.Error) {
                    _voiceState.value = VoiceSessionUiState.Idle
                }
            }
        }
    }

    // --- FEEDBACK & ACCOUNT ---

    fun submitFeedback(rating: Int, comment: String) {
        if (isGuest) {
            _statusBanner.value = "Sign in with Google to submit feedback to Cloud."
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.logSystemEvent(
                category = "feedback",
                message = comment.ifBlank { "Rating $rating/5" },
                rating = rating.toLong(),
                screen = "ProfileScreen"
            )
            _statusBanner.value = if (res.isSuccess) {
                "Thank you! Feedback submitted."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to submit feedback."
            }
        }
    }

    fun deleteAccountData(onComplete: () -> Unit) {
        if (isGuest) {
            onComplete()
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.deleteUserAccountData(currentUserId)
            if (res.isSuccess) {
                onComplete()
            } else {
                _statusBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Could not delete account data."
            }
        }
    }

    // --- ADMIN ACTIONS ---

    fun adminUpdateUser(targetUid: String, status: String, plan: String, role: String) {
        if (isGuest) return
        viewModelScope.launch {
            val res = firestoreRepo.updateUserAdmin(targetUid, status, plan, role)
            _statusBanner.value = if (res.isSuccess) {
                "User updated ($status, $plan)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to update user."
            }
        }
    }

    fun adminSaveConfig(config: AppConfig) {
        if (isGuest) return
        viewModelScope.launch {
            val res = firestoreRepo.updateAppConfig(config)
            _statusBanner.value = if (res.isSuccess) {
                "App configuration saved & published!"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to save configuration."
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayer.stop()
        try {
            activeLiveSession?.stopAudioConversation()
        } catch (_: Exception) {
        }
    }
}
