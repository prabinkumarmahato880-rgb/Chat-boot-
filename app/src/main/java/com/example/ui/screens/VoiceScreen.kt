package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.AppLanguage
import com.example.model.HumanTalkStyle
import com.example.model.VoiceOption
import com.example.ui.components.AllLanguagesChip
import com.example.ui.components.AllLanguagesPickerDialog
import com.example.ui.components.LanguageSelectorPill
import com.example.util.BilingualStrings
import com.example.viewmodel.VoiceSessionUiState
import com.example.viewmodel.VoiceTranscriptLine
import java.util.Locale

private val humanTalkTopics = listOf(
    "Let's talk like close friends today!" to "Friendly chat",
    "मसँग नेपालीमा रमाइलो कुराकानी गरौँ!" to "नेपाली संवाद",
    "Help me practice a job interview with one question at a time." to "Mock Interview",
    "Help me practice natural English speaking and gently fix my phrasing." to "English Coach",
    "Tell me a short interactive story and ask what I would do next." to "Interactive Story"
)

@Composable
fun VoiceScreen(
    appLanguage: AppLanguage,
    textTalkLanguage: String,
    voiceOption: VoiceOption,
    talkStyle: HumanTalkStyle,
    handsFreeMode: Boolean,
    voiceState: VoiceSessionUiState,
    isMuted: Boolean,
    callSeconds: Long,
    transcripts: List<VoiceTranscriptLine>,
    onLanguageSelected: (AppLanguage) -> Unit,
    onTextTalkLanguageSelected: (String) -> Unit,
    onVoiceOptionSelected: (VoiceOption) -> Unit,
    onTalkStyleSelected: (HumanTalkStyle) -> Unit,
    onHandsFreeChanged: (Boolean) -> Unit,
    onStartVoice: (String?) -> Unit,
    onSendVoiceNote: (String) -> Unit,
    onToggleMute: () -> Unit,
    onTogglePause: () -> Unit,
    onStopVoice: () -> Unit,
    onSaveTranscript: () -> Unit,
    onClearTranscript: () -> Unit
) {
    val context = LocalContext.current
    val copy = BilingualStrings.forLanguage(appLanguage)
    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }
    var pendingTopic by remember { mutableStateOf<String?>(null) }
    var noteInput by remember { mutableStateOf("") }
    var showAllLanguagesDialog by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            val topicToStart = pendingTopic
            pendingTopic = null
            onStartVoice(topicToStart)
        } else {
            pendingTopic = null
            permissionDeniedMsg = "Microphone permission is required for Human Talk with AI."
        }
    }

    fun ensureMicAndStart(topic: String? = null) {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            permissionDeniedMsg = null
            onStartVoice(topic)
        } else {
            pendingTopic = topic
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val formattedDuration = remember(callSeconds) {
        val m = callSeconds / 60L
        val s = callSeconds % 60L
        String.format(Locale.US, "%02d:%02d", m, s)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.voiceTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Natural two-way human dialogue • All World Languages",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LanguageSelectorPill(
                        currentLanguage = appLanguage,
                        onSelectLanguage = onLanguageSelected
                    )
                }
            }

            // Human Talk Persona & Voice Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Human Talk Style",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            AllLanguagesChip(
                                selectedLanguage = textTalkLanguage,
                                onClick = { showAllLanguagesDialog = true }
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(HumanTalkStyle.entries) { style ->
                                FilterChip(
                                    selected = talkStyle == style,
                                    onClick = { onTalkStyleSelected(style) },
                                    label = {
                                        Text(if (appLanguage == AppLanguage.NEPALI) style.labelNe else style.labelEn)
                                    },
                                    modifier = Modifier.testTag("human_talk_style_${style.key}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("AI Voice", style = MaterialTheme.typography.labelLarge)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VoiceOption.entries.forEach { option ->
                                    FilterChip(
                                        selected = voiceOption == option,
                                        onClick = { onVoiceOptionSelected(option) },
                                        label = {
                                            Text(
                                                if (appLanguage == AppLanguage.NEPALI) option.labelNe else option.labelEn
                                            )
                                        },
                                        modifier = Modifier.testTag("voice_option_${option.id.lowercase()}")
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = copy.handsFree,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Switch(
                                checked = handsFreeMode,
                                onCheckedChange = onHandsFreeChanged,
                                modifier = Modifier.testTag("hands_free_switch")
                            )
                        }
                    }
                }
            }

            // Central Interactive Human Talk Orb
            item {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(
                        1.dp,
                        if (voiceState == VoiceSessionUiState.Active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (voiceState == VoiceSessionUiState.Active || voiceState == VoiceSessionUiState.Paused) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "LIVE • $formattedDuration",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        val isLive = voiceState == VoiceSessionUiState.Active && !isMuted
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(120.dp)
                                .scale(if (isLive) pulseScale else 1f)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary.copy(
                                                alpha = if (isLive) 0.45f else 0.18f
                                            ),
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f)
                                        )
                                    )
                                )
                                .border(
                                    2.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = if (isLive) 0.9f else 0.35f),
                                    CircleShape
                                )
                        ) {
                            if (voiceState is VoiceSessionUiState.Connecting) {
                                CircularProgressIndicator(modifier = Modifier.size(38.dp))
                            } else {
                                Icon(
                                    imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.GraphicEq,
                                    contentDescription = "Human talk status",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(50.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val statusText = when (voiceState) {
                            is VoiceSessionUiState.Idle -> "Tap Start for natural human-like AI talk"
                            is VoiceSessionUiState.Connecting -> "Connecting to Gemini Human Talk..."
                            is VoiceSessionUiState.Active -> if (isMuted) "Microphone Muted" else "Talking Live — Interrupt anytime"
                            is VoiceSessionUiState.Paused -> "Human Talk Paused"
                            is VoiceSessionUiState.Error -> voiceState.message
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (voiceState is VoiceSessionUiState.Error) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            textAlign = TextAlign.Center
                        )

                        if (permissionDeniedMsg != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = permissionDeniedMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Voice Controls
                        if (voiceState is VoiceSessionUiState.Idle || voiceState is VoiceSessionUiState.Error) {
                            Button(
                                onClick = { ensureMicAndStart(null) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("start_voice_button")
                            ) {
                                Icon(Icons.Rounded.Mic, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(copy.startVoice, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onToggleMute,
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = if (isMuted) {
                                            MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    ),
                                    modifier = Modifier
                                        .size(54.dp)
                                        .testTag("mute_voice_button")
                                ) {
                                    Icon(
                                        imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                        contentDescription = if (isMuted) copy.unmuteMic else copy.muteMic
                                    )
                                }

                                IconButton(
                                    onClick = onTogglePause,
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                    modifier = Modifier
                                        .size(54.dp)
                                        .testTag("pause_voice_button")
                                ) {
                                    Icon(
                                        imageVector = if (voiceState == VoiceSessionUiState.Paused) {
                                            Icons.Rounded.PlayArrow
                                        } else {
                                            Icons.Rounded.Pause
                                        },
                                        contentDescription = if (voiceState == VoiceSessionUiState.Paused) {
                                            copy.resumeVoice
                                        } else {
                                            copy.pauseVoice
                                        }
                                    )
                                }

                                Button(
                                    onClick = onStopVoice,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("stop_voice_button")
                                ) {
                                    Icon(Icons.Rounded.CallEnd, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(copy.stopVoice)
                                }
                            }
                        }
                    }
                }
            }

            // Conversation Starters + Mid-Call Text Note
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick Talk Starters",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(humanTalkTopics) { (promptText, chipTitle) ->
                            Surface(
                                onClick = {
                                    if (voiceState == VoiceSessionUiState.Active || voiceState == VoiceSessionUiState.Paused) {
                                        onSendVoiceNote(promptText)
                                    } else {
                                        ensureMicAndStart(promptText)
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                modifier = Modifier.testTag("human_talk_topic_chip")
                            ) {
                                Text(
                                    text = chipTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = noteInput,
                            onValueChange = { noteInput = it },
                            placeholder = { Text("Type a note or question during talk...") },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("human_talk_note_input")
                        )
                        IconButton(
                            onClick = {
                                if (noteInput.isNotBlank()) {
                                    val txt = noteInput
                                    noteInput = ""
                                    if (voiceState == VoiceSessionUiState.Active || voiceState == VoiceSessionUiState.Paused) {
                                        onSendVoiceNote(txt)
                                    } else {
                                        ensureMicAndStart(txt)
                                    }
                                }
                            },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("human_talk_send_note_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send text to Human Talk"
                            )
                        }
                    }
                }
            }

            // Live Transcriptions Header + Save / Clear
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Conversation Transcript",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (transcripts.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = onSaveTranscript,
                                modifier = Modifier.testTag("save_human_talk_button")
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save to Chats")
                            }
                            TextButton(
                                onClick = onClearTranscript,
                                modifier = Modifier.testTag("clear_human_talk_button")
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            if (transcripts.isEmpty()) {
                item {
                    Text(
                        text = "Real-time speech-to-text transcripts will appear here as you talk naturally with SmartAI.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(transcripts, key = { it.id }) { line ->
                    val isMe = line.speaker == "You"
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isMe) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = line.speaker,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showAllLanguagesDialog) {
        AllLanguagesPickerDialog(
            currentLanguage = textTalkLanguage,
            onSelectLanguage = onTextTalkLanguageSelected,
            onDismiss = { showAllLanguagesDialog = false }
        )
    }
}
