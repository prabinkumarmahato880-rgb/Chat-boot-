package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppLanguage
import com.example.model.ChatMessage
import com.example.model.ChatMode
import com.example.model.Conversation
import com.example.model.UiState
import com.example.model.WorldTalkLanguages
import com.example.ui.components.AllLanguagesChip
import com.example.ui.components.AllLanguagesPickerDialog
import com.example.ui.components.LanguageSelectorPill
import com.example.util.BilingualStrings
import com.example.util.ImageUtils
import com.example.viewmodel.ChatStreamingState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    appLanguage: AppLanguage,
    textTalkLanguage: String,
    chatMode: ChatMode,
    highThinkingEnabled: Boolean,
    searchGroundingEnabled: Boolean,
    conversationsState: UiState<List<Conversation>>,
    activeConversationId: String?,
    messagesState: UiState<List<ChatMessage>>,
    streamingState: ChatStreamingState,
    speakingMessageId: String?,
    ttsError: String?,
    onClearTtsError: () -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onTextTalkLanguageSelected: (String) -> Unit,
    onModeSelected: (ChatMode) -> Unit,
    onToggleHighThinking: (Boolean) -> Unit,
    onToggleSearchGrounding: (Boolean) -> Unit,
    onSelectConversation: (String?) -> Unit,
    onNewChat: () -> Unit,
    onDeleteConversation: (String) -> Unit,
    onSendMessage: (String, Bitmap?) -> Unit,
    onRegenerate: () -> Unit,
    onEditMessage: (String, String, String) -> Unit,
    onRateMessage: (String, String, Long) -> Unit,
    onSpeakMessage: (String, String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val copy = BilingualStrings.forLanguage(appLanguage)
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showAllLanguagesDialog by remember { mutableStateOf(false) }
    var historySearch by remember { mutableStateOf("") }
    var editingMsg by remember { mutableStateOf<ChatMessage?>(null) }
    var editingText by remember { mutableStateOf("") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                attachedBitmap = ImageUtils.loadScaledBitmapFromUri(context, uri)
            }
        }
    }

    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(messages.size, streamingState.streamingText.length) {
        if (messages.isNotEmpty() || streamingState.isStreaming) {
            val target = (messages.size + if (streamingState.isStreaming) 1 else 0 - 1).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize()
        ) {
            // Top Controls Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chat_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Chat history"
                        )
                    }
                    IconButton(
                        onClick = onNewChat,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("new_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = copy.newChat
                        )
                    }
                    Text(
                        text = if (appLanguage == AppLanguage.NEPALI) chatMode.labelNe else chatMode.labelEn,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                LanguageSelectorPill(
                    currentLanguage = appLanguage,
                    onSelectLanguage = onLanguageSelected
                )
            }

            // Mode & AI Capability Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ChatMode.entries) { mode ->
                    FilterChip(
                        selected = chatMode == mode,
                        onClick = { onModeSelected(mode) },
                        label = { Text(if (appLanguage == AppLanguage.NEPALI) mode.labelNe else mode.labelEn) },
                        modifier = Modifier.testTag("chat_mode_${mode.key}")
                    )
                }
                item {
                    AllLanguagesChip(
                        selectedLanguage = textTalkLanguage,
                        onClick = { showAllLanguagesDialog = true }
                    )
                }
                item {
                    FilterChip(
                        selected = highThinkingEnabled,
                        onClick = { onToggleHighThinking(!highThinkingEnabled) },
                        label = { Text("Deep Think") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("toggle_high_thinking")
                    )
                }
                item {
                    FilterChip(
                        selected = searchGroundingEnabled,
                        onClick = { onToggleSearchGrounding(!searchGroundingEnabled) },
                        label = { Text("Web Search") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.TravelExplore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("toggle_search_grounding")
                    )
                }
            }

            if (ttsError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ttsError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearTtsError, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Messages Feed
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (messages.isEmpty() && !streamingState.isStreaming) {
                    item {
                        EmptyChatGuideCard(
                            chatMode = chatMode,
                            textTalkLanguage = textTalkLanguage,
                            onPromptClick = { onSendMessage(it, null) }
                        )
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    ChatBubbleItem(
                        message = msg,
                        isSpeaking = speakingMessageId == msg.id,
                        isLastModelMessage = msg.role == "model" && msg.id == messages.lastOrNull { it.role == "model" }?.id,
                        thinkingLabel = copy.thinkingLabel,
                        sourcesLabel = copy.sourcesLabel,
                        onCopy = {
                            clipboard.setText(AnnotatedString(msg.text))
                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        },
                        onShare = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, msg.text)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share AI Response"))
                        },
                        onSpeak = { onSpeakMessage(msg.id, msg.text) },
                        onEdit = {
                            editingMsg = msg
                            editingText = msg.text
                        },
                        onRegenerate = onRegenerate,
                        onRate = { rating ->
                            activeConversationId?.let { convId ->
                                onRateMessage(convId, msg.id, rating)
                            }
                        }
                    )
                }

                if (streamingState.isStreaming) {
                    item {
                        StreamingBubble(
                            streamingText = streamingState.streamingText,
                            streamingThoughts = streamingState.streamingThoughts,
                            modelUsed = streamingState.modelUsed
                        )
                    }
                }

                if (streamingState.errorMessage != null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                            )
                        ) {
                            Text(
                                text = streamingState.errorMessage,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }

            // Attached image preview
            if (attachedBitmap != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Image(
                            bitmap = attachedBitmap!!.asImageBitmap(),
                            contentDescription = "Attached image for analysis",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        IconButton(
                            onClick = { attachedBitmap = null },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(24.dp)
                                .background(MaterialTheme.colorScheme.surface, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove image",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (chatMode == ChatMode.MATH) "Math photo ready (Vision)" else "Image attached for analysis",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Chat Input Bar
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chat_attach_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = "Attach photo for analysis or math solving",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = when (chatMode) {
                                    ChatMode.MATH -> "Type a math problem or attach photo..."
                                    ChatMode.HUMAN_TALK -> {
                                        val targetLang = if (textTalkLanguage == WorldTalkLanguages.AUTO_ALL) {
                                            "any language"
                                        } else {
                                            textTalkLanguage
                                        }
                                        "Talk like a human in $targetLang..."
                                    }
                                    else -> copy.askPlaceholder
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input"),
                        shape = RoundedCornerShape(22.dp),
                        maxLines = 4
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = {
                            val textToSend = inputText
                            val imgToSend = attachedBitmap
                            inputText = ""
                            attachedBitmap = null
                            onSendMessage(textToSend, imgToSend)
                        },
                        enabled = !streamingState.isStreaming && (inputText.isNotBlank() || attachedBitmap != null),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_send_button")
                    ) {
                        if (streamingState.isStreaming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = copy.send
                            )
                        }
                    }
                }
            }
        }
    }

    // Chat History Sheet with Search & Delete
    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = copy.recentChatsTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = historySearch,
                    onValueChange = { historySearch = it },
                    placeholder = { Text("Search conversations...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_search_input")
                )
                Spacer(modifier = Modifier.height(12.dp))

                val convs = (conversationsState as? UiState.Success)?.data.orEmpty()
                    .filter {
                        historySearch.isBlank() ||
                            it.title.contains(historySearch, ignoreCase = true) ||
                            it.lastMessagePreview.contains(historySearch, ignoreCase = true)
                    }

                if (convs.isEmpty()) {
                    Text(
                        text = copy.noChatsYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(320.dp)
                    ) {
                        items(convs, key = { it.id }) { conv ->
                            Card(
                                onClick = {
                                    onSelectConversation(conv.id)
                                    showHistorySheet = false
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (conv.id == activeConversationId) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = conv.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = conv.lastMessagePreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteConversation(conv.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete conversation",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Edit Message Dialog
    if (editingMsg != null) {
        AlertDialog(
            onDismissRequest = { editingMsg = null },
            title = { Text("Edit Message") },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 5
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val convId = activeConversationId
                        val target = editingMsg
                        if (convId != null && target != null && editingText.isNotBlank()) {
                            onEditMessage(convId, target.id, editingText.trim())
                        }
                        editingMsg = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMsg = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAllLanguagesDialog) {
        AllLanguagesPickerDialog(
            currentLanguage = textTalkLanguage,
            onSelectLanguage = onTextTalkLanguageSelected,
            onDismiss = { showAllLanguagesDialog = false }
        )
    }
}

@Composable
private fun EmptyChatGuideCard(
    chatMode: ChatMode,
    textTalkLanguage: String,
    onPromptClick: (String) -> Unit
) {
    val suggestions = when (chatMode) {
        ChatMode.HUMAN_TALK -> listOf(
            "नमस्ते साथी! आजको दिन कस्तो रह्यो? (Nepali)",
            "नमस्ते! आज बात करते हैं — आप कैसे हैं? (Hindi)",
            "¡Hola amigo! Hablemos de la vida cotidiana. (Spanish)",
            "こんにちは！友達みたいに楽しく話しましょう。(Japanese)",
            "مرحباً صديقي! كيف حالك اليوم؟ (Arabic)",
            "Hey friend, let's have a warm human-style chat!"
        )
        ChatMode.MATH -> listOf(
            "Solve 250 × 45 step by step.",
            "Solve the quadratic equation x² - 5x + 6 = 0.",
            "Find the derivative of f(x) = 3x³ + 2x - 7."
        )
        ChatMode.GUIDE -> listOf(
            "Guide me step by step on how to use Voice Talk and Image Studio.",
            "What Nepali commands can I ask SmartAI?"
        )
        ChatMode.CHAT -> listOf(
            "मसँग नेपालीमा कुरा गर्नुहोस्।",
            "Translate 'Knowledge is power' into Nepali, Hindi, Spanish & Japanese.",
            "Write a professional email requesting 2 days leave."
        )
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (chatMode) {
                        ChatMode.MATH -> "Step-by-Step Math Solver"
                        ChatMode.HUMAN_TALK -> "Human Talk in All Languages"
                        ChatMode.GUIDE -> "SmartAI Guide & Commands"
                        ChatMode.CHAT -> "SmartAI Multilingual Chat"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (chatMode == ChatMode.HUMAN_TALK) {
                    "Active language: $textTalkLanguage. Write naturally in any world language and talk like a human friend."
                } else {
                    "Write in any language ($textTalkLanguage), attach photos to solve or analyze, or toggle Deep Think & Web Search above."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            suggestions.forEach { sample ->
                Surface(
                    onClick = { onPromptClick(sample) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = sample,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    message: ChatMessage,
    isSpeaking: Boolean,
    isLastModelMessage: Boolean,
    thinkingLabel: String,
    sourcesLabel: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSpeak: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onRate: (Long) -> Unit
) {
    val isUser = message.role == "user"
    var showThoughts by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp
            ),
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            border = if (!isUser) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            } else null,
            modifier = Modifier.widthIn(max = 640.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (message.hasImage && isUser) {
                    Text(
                        text = "[Attached Image]",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                if (!isUser && !message.thoughtSummary.isNullOrBlank()) {
                    Surface(
                        onClick = { showThoughts = !showThoughts },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Psychology,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = thinkingLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Icon(
                                    imageVector = if (showThoughts) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle thoughts",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(visible = showThoughts) {
                                Text(
                                    text = message.thoughtSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                if (!isUser && !message.searchSources.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = sourcesLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    message.searchSources.take(4).forEach { source ->
                        Text(
                            text = "• $source",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Action Row
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!isUser) {
                        IconButton(onClick = onSpeak, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isSpeaking) "Stop speech" else "Listen aloud",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy message",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share message",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit message",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (!isUser && isLastModelMessage) {
                        IconButton(onClick = onRegenerate, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Regenerate answer",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (!isUser) {
                        IconButton(
                            onClick = { onRate(if (message.rating == 1L) 0L else 1L) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = "Helpful",
                                tint = if (message.rating == 1L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { onRate(if (message.rating == -1L) 0L else -1L) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbDown,
                                contentDescription = "Not helpful",
                                tint = if (message.rating == -1L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(
    streamingText: String,
    streamingThoughts: String,
    modelUsed: String
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (modelUsed.isNotBlank()) "SmartAI ($modelUsed)" else "SmartAI is thinking...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (streamingThoughts.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = streamingThoughts,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (streamingText.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = streamingText,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}
