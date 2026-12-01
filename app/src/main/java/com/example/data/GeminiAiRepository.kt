package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AppLanguage
import com.example.model.ChatMessage
import com.example.model.ChatMode
import com.example.model.HumanTalkStyle
import com.example.model.ImageQualityOption
import com.example.model.ImageStyleOption
import com.example.model.VoiceOption
import com.example.model.WorldTalkLanguages
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Transcription
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

data class StreamChunkUpdate(
    val accumulatedText: String,
    val accumulatedThoughts: String,
    val searchSources: List<String>,
    val modelUsed: String
)

class GeminiAiRepository {

    companion object {
        private const val TAG = "GeminiAiRepository"
        const val MODEL_CHAT_SEARCH = "gemini-4-hydrogen"
        const val MODEL_THINKING = "gemini-4-carbon"
        const val MODEL_VISION = "gemini-4-neon"
        const val MODEL_FAST = "gemini-3.1-flash-lite"
        const val MODEL_IMAGE_STANDARD = "gemini-nano-banana-2.1"
        const val MODEL_IMAGE_PRO = "gemini-3-pro-image-preview"
        const val MODEL_TTS = "gemini-3.8-flash-tts"
        const val MODEL_LIVE = "gemini-3.8-live"
    }

    private fun ai() = Firebase.ai(backend = GenerativeBackend.googleAI())

    private val fastTitleModel: GenerativeModel by lazy {
        ai().generativeModel(modelName = MODEL_FAST)
    }

    private fun buildSystemInstruction(
        language: AppLanguage,
        mode: ChatMode,
        textTalkLanguage: String = WorldTalkLanguages.AUTO_ALL
    ): Content {
        val langRule = when {
            textTalkLanguage != WorldTalkLanguages.AUTO_ALL && textTalkLanguage.isNotBlank() ->
                "Respond naturally, warmly, and fluently in $textTalkLanguage (including proper script, tone, and idioms). If the user explicitly asks for a translation, provide both languages clearly."
            language == AppLanguage.NEPALI ->
                "Respond primarily in natural, clear Nepali (नेपाली देवनागरी लिपि), using clear formatting."
            language == AppLanguage.ENGLISH ->
                "Respond in clear, natural English."
            else ->
                "Automatically detect whatever language the user writes in (English, Nepali, Hindi, Spanish, French, Arabic, Chinese, Japanese, Korean, Maithili, Newari, German, Portuguese, Bengali, Urdu, or ANY world language) and reply fluently in that exact same language. If asked to translate between any languages, provide accurate, natural translations."
        }
        val modeRule = when (mode) {
            ChatMode.MATH -> "You are SmartAI Math Solver. Solve arithmetic, algebra, geometry, trigonometry, calculus, statistics, fractions, percentages, and probability. Always explain EVERY step clearly, show intermediate formulas neatly, and highlight the final answer clearly."
            ChatMode.GUIDE -> "You are SmartAI Guide & Command Assistant. Explain step-by-step how to use every SmartAI feature: Text Chat (All Languages & translation), Human Talk (voice and text), AI Image Studio (styles 3D/Realistic/Cinematic/Anime/Cartoon/DSLR/Digital Art, Standard 1K / HD 2K / 4K, photo editing), and Math Solver (typed or photo equations). Give helpful example commands."
            ChatMode.HUMAN_TALK -> "You are SmartAI in Human Talk Text Mode. Write like a warm, genuine, empathetic human friend rather than a formal AI. Use natural conversational flow, cultural nuance, and ask engaging follow-up questions in the user's language."
            ChatMode.CHAT -> "You are SmartAI Assistant — a friendly, intelligent, multilingual AI assistant fluent in all languages. Help users with general knowledge, human conversations, stories, emails, applications, captions, coding, explanations, and translations."
        }
        return content { text("$modeRule\n$langRule") }
    }

    fun streamChatResponse(
        prompt: String,
        history: List<ChatMessage>,
        attachedImage: Bitmap?,
        language: AppLanguage,
        mode: ChatMode,
        useHighThinking: Boolean,
        useSearchGrounding: Boolean,
        preferredChatModel: String,
        textTalkLanguage: String = WorldTalkLanguages.AUTO_ALL
    ): Flow<StreamChunkUpdate> = flow {
        val modelName: String
        val model: GenerativeModel = when {
            attachedImage != null -> {
                modelName = MODEL_VISION
                ai().generativeModel(
                    modelName = MODEL_VISION,
                    systemInstruction = buildSystemInstruction(language, mode, textTalkLanguage)
                )
            }
            useHighThinking || mode == ChatMode.MATH -> {
                modelName = MODEL_THINKING
                // ThinkingLevel.HIGH on gemini-4-carbon; maxOutputTokens intentionally omitted.
                val config = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                        includeThoughts = true
                    }
                }
                ai().generativeModel(
                    modelName = MODEL_THINKING,
                    generationConfig = config,
                    systemInstruction = buildSystemInstruction(language, mode, textTalkLanguage)
                )
            }
            else -> {
                modelName = preferredChatModel.ifBlank { MODEL_CHAT_SEARCH }
                val tools = if (useSearchGrounding) listOf(Tool.googleSearch()) else emptyList()
                ai().generativeModel(
                    modelName = modelName,
                    tools = tools,
                    systemInstruction = buildSystemInstruction(language, mode, textTalkLanguage)
                )
            }
        }

        val textBuilder = StringBuilder()
        val thoughtsBuilder = StringBuilder()
        val sources = linkedSetOf<String>()

        withTimeout(60_000L) {
            if (attachedImage != null) {
                val inputContent = content {
                    image(attachedImage)
                    text(prompt)
                }
                model.generateContentStream(inputContent).collect { chunk ->
                    chunk.thoughtSummary?.let { thoughtsBuilder.append(it) }
                    chunk.text?.let { textBuilder.append(it) }
                    chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { g ->
                        val title = g.web?.title
                        val uri = g.web?.uri
                        if (!uri.isNullOrBlank()) {
                            sources.add(if (!title.isNullOrBlank()) "$title — $uri" else uri)
                        }
                    }
                    emit(
                        StreamChunkUpdate(
                            accumulatedText = textBuilder.toString(),
                            accumulatedThoughts = thoughtsBuilder.toString(),
                            searchSources = sources.toList(),
                            modelUsed = modelName
                        )
                    )
                }
            } else {
                val chatHistory = history
                    .filter { it.text.isNotBlank() }
                    .takeLast(16)
                    .map { msg ->
                        content(if (msg.role == "model") "model" else "user") {
                            text(msg.text)
                        }
                    }
                val chat = model.startChat(history = chatHistory)
                chat.sendMessageStream(prompt).collect { chunk ->
                    chunk.thoughtSummary?.let { thoughtsBuilder.append(it) }
                    chunk.text?.let { textBuilder.append(it) }
                    chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { g ->
                        val title = g.web?.title
                        val uri = g.web?.uri
                        if (!uri.isNullOrBlank()) {
                            sources.add(if (!title.isNullOrBlank()) "$title — $uri" else uri)
                        }
                    }
                    emit(
                        StreamChunkUpdate(
                            accumulatedText = textBuilder.toString(),
                            accumulatedThoughts = thoughtsBuilder.toString(),
                            searchSources = sources.toList(),
                            modelUsed = modelName
                        )
                    )
                }
            }
        }
    }

    suspend fun generateQuickTitle(firstMessage: String): String {
        return try {
            withTimeout(15_000L) {
                val response = fastTitleModel.generateContent(
                    "Summarize this user message into a short 2 to 5 word chat title in the same language (no quotes): $firstMessage"
                )
                response.text?.trim()?.take(60)?.ifBlank { firstMessage.take(36) }
                    ?: firstMessage.take(36)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            firstMessage.take(36)
        }
    }

    suspend fun generateOrEditImage(
        prompt: String,
        style: ImageStyleOption,
        quality: ImageQualityOption,
        aspectRatio: AspectRatio,
        sourceBitmap: Bitmap? = null
    ): Pair<Bitmap, String> {
        val selectedModel = if (sourceBitmap != null) MODEL_IMAGE_STANDARD else quality.modelName
        val imageSize = when (quality) {
            ImageQualityOption.STANDARD_1K -> ImageSize.SIZE_1K
            ImageQualityOption.HD_2K -> ImageSize.SIZE_2K
            ImageQualityOption.ULTRA_4K -> ImageSize.SIZE_4K
        }
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder()
                .setAspectRatio(aspectRatio)
                .setImageSize(imageSize)
                .build()
        }
        val model = ai().generativeModel(
            modelName = selectedModel,
            generationConfig = config
        )

        val enrichedPrompt = if (sourceBitmap != null) {
            "Edit this image according to the instruction while preserving quality (${style.promptModifier}): $prompt"
        } else {
            "$prompt, style: ${style.promptModifier}"
        }

        val response = withTimeout(60_000L) {
            if (sourceBitmap != null) {
                model.generateContent(
                    content {
                        image(sourceBitmap)
                        text(enrichedPrompt)
                    }
                )
            } else {
                model.generateContent(enrichedPrompt)
            }
        }

        val bitmap = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()?.image
            ?: throw IllegalStateException("No image was returned by $selectedModel.")

        return bitmap to selectedModel
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun synthesizeSpeechPcm(
        text: String,
        voice: VoiceOption,
        language: AppLanguage
    ): ByteArray {
        val cleanText = text.take(1500)
        val langCode = when (language) {
            AppLanguage.ENGLISH -> "en-US"
            else -> null
        }
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = if (langCode != null) {
                SpeechConfig(voice = Voice(voice.geminiVoiceName), languageCode = langCode)
            } else {
                SpeechConfig(voice = Voice(voice.geminiVoiceName))
            }
        }
        val model = ai().generativeModel(
            modelName = MODEL_TTS,
            generationConfig = config
        )
        val response = withTimeout(45_000L) {
            model.generateContent("Read the following aloud naturally and clearly:\n$cleanText")
        }
        val part = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<InlineDataPart>()
            ?.firstOrNull()
            ?: throw IllegalStateException("No audio data returned by $MODEL_TTS.")
        return part.inlineData
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun connectLiveSession(
        voice: VoiceOption,
        language: AppLanguage,
        handsFree: Boolean,
        talkStyle: HumanTalkStyle = HumanTalkStyle.FRIENDLY,
        initialTopic: String? = null,
        textTalkLanguage: String = WorldTalkLanguages.AUTO_ALL
    ): LiveSession {
        val langPrompt = when {
            textTalkLanguage != WorldTalkLanguages.AUTO_ALL && textTalkLanguage.isNotBlank() ->
                "Speak naturally and warmly in $textTalkLanguage."
            language == AppLanguage.NEPALI -> "Speak naturally in warm, everyday Nepali (नेपाली)."
            language == AppLanguage.ENGLISH -> "Speak naturally in warm, everyday English."
            else -> "Detect whichever language the user speaks (Nepali, English, Hindi, or any language) and reply naturally in that same language."
        }
        val turnModeNote = if (handsFree) {
            "Keep replies conversational, human-like, and concise (2-4 spoken sentences) so back-and-forth dialogue feels effortless."
        } else {
            "Speak clearly and concisely like a real person."
        }
        val topicNote = initialTopic?.takeIf { it.isNotBlank() }?.let {
            "Start and center the conversation around this topic: \"$it\"."
        }.orEmpty()
        val liveModel = ai().liveModel(
            modelName = MODEL_LIVE,
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(voice.geminiVoiceName))
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            },
            systemInstruction = content {
                text("You are SmartAI in Human Talk mode. ${talkStyle.instruction} $langPrompt $turnModeNote $topicNote Never read markdown symbols aloud.")
            }
        )
        return withTimeout(30_000L) {
            liveModel.connect()
        }
    }
}
