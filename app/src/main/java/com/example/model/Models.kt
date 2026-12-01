package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "User",
    val email: String = "",
    val photoUrl: String? = null,
    val role: String = "user", // "user" | "admin"
    val plan: String = "free", // "free" | "premium"
    val status: String = "active", // "active" | "blocked"
    val preferredLanguage: String = "auto", // "auto" | "en" | "ne"
    val preferredVoice: String = "Female", // "Female" | "Male"
    val dailyUsageCount: Long = 0L,
    val lastActiveDate: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Chat",
    val mode: String = "chat", // "chat" | "math" | "guide"
    val language: String = "auto", // "auto" | "en" | "ne"
    val lastMessagePreview: String = "",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user", // "user" | "model"
    val text: String = "",
    val hasImage: Boolean = false,
    val rating: Long = 0L, // -1, 0, 1
    val thoughtSummary: String? = null,
    val modelUsed: String? = null,
    val searchSources: List<String>? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedImage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val prompt: String = "",
    val style: String = "Realistic",
    val quality: String = "Standard (1K)",
    val aspectRatio: String = "1:1",
    val modelUsed: String = "gemini-nano-banana-2.1",
    val localPath: String = "",
    val thumbnailBase64: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppConfig(
    @DocumentId val id: String = "global",
    val maintenanceMode: Boolean = false,
    val chatEnabled: Boolean = true,
    val voiceEnabled: Boolean = true,
    val imageGenEnabled: Boolean = true,
    val mathSolverEnabled: Boolean = true,
    val searchGroundingEnabled: Boolean = true,
    val highThinkingEnabled: Boolean = true,
    val defaultChatModel: String = "gemini-4-hydrogen",
    val defaultImageModel: String = "gemini-nano-banana-2.1",
    val freeDailyLimit: Long = 50L,
    val premiumDailyLimit: Long = 1000L,
    val announcementTitle: String = "",
    val announcementBody: String = "",
    val announcementActive: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SystemLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "feedback", // "ai_error" | "firestore_error" | "feedback"
    val message: String = "",
    val rating: Long = 0L,
    val screen: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class AppLanguage(val code: String, val label: String, val nativeLabel: String) {
    AUTO("auto", "Auto", "Auto (EN/ने)"),
    ENGLISH("en", "English", "English"),
    NEPALI("ne", "Nepali", "नेपाली");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class ChatMode(val key: String, val labelEn: String, val labelNe: String) {
    CHAT("chat", "Smart Chat", "स्मार्ट च्याट"),
    HUMAN_TALK("human_talk", "Human Talk", "मानवीय संवाद"),
    MATH("math", "Math Solver", "गणित समाधान"),
    GUIDE("guide", "AI Guide", "एआई गाइड");

    companion object {
        fun fromKey(key: String?): ChatMode =
            entries.firstOrNull { it.key == key } ?: CHAT
    }
}

enum class VoiceOption(val id: String, val geminiVoiceName: String, val labelEn: String, val labelNe: String) {
    FEMALE("Female", "Kore", "Female (Kore)", "महिला (Kore)"),
    MALE("Male", "Puck", "Male (Puck)", "पुरुष (Puck)");

    companion object {
        fun fromId(id: String?): VoiceOption =
            entries.firstOrNull { it.id == id } ?: FEMALE
    }
}

enum class ImageStyleOption(val label: String, val promptModifier: String) {
    REALISTIC("Realistic", "photorealistic, ultra detailed, natural lighting"),
    CINEMATIC("Cinematic", "cinematic film still, dramatic lighting, anamorphic lens, 35mm"),
    THREE_D("3D", "3D octane render, smooth volumetric lighting, Pixar-grade surface detail"),
    ANIME("Anime", "vibrant modern anime illustration, crisp linework, atmospheric cel shading"),
    CARTOON("Cartoon", "stylized colorful cartoon illustration, expressive shapes, clean lines"),
    DSLR("DSLR", "shot on full-frame DSLR 85mm f/1.4, shallow depth of field, sharp focus"),
    DIGITAL_ART("Digital Art", "concept digital painting, rich brushwork, luminous color palette")
}

enum class ImageQualityOption(val label: String, val modelName: String, val sizeLabel: String) {
    STANDARD_1K("Standard 1K", "gemini-nano-banana-2.1", "1K"),
    HD_2K("HD 2K", "gemini-3-pro-image-preview", "2K"),
    ULTRA_4K("4K Pro", "gemini-3-pro-image-preview", "4K")
}

enum class ThemeMode(val key: String, val labelEn: String, val labelNe: String) {
    DARK("dark", "Dark", "डार्क"),
    LIGHT("light", "Light", "लाइट"),
    SYSTEM("system", "System", "सिस्टम");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

enum class HumanTalkStyle(
    val key: String,
    val labelEn: String,
    val labelNe: String,
    val instruction: String
) {
    FRIENDLY(
        key = "friendly",
        labelEn = "Friendly Talk",
        labelNe = "मित्रवत कुराकानी",
        instruction = "Speak like a warm, genuine human friend. Use natural conversational flow, react with empathy, avoid robotic lists, and ask thoughtful follow-up questions to keep the talk engaging."
    ),
    LANGUAGE_COACH(
        key = "coach",
        labelEn = "NE/EN Practice",
        labelNe = "भाषा अभ्यास",
        instruction = "Act like a patient, encouraging human language partner for Nepali and English conversation practice. Respond naturally, gently offer clearer phrasing when helpful, and keep the conversation flowing."
    ),
    INTERVIEW(
        key = "interview",
        labelEn = "Mock Interview",
        labelNe = "अन्तर्वार्ता अभ्यास",
        instruction = "Act as a realistic, supportive human interviewer or speaking coach. Ask one clear question at a time, listen attentively, give brief human feedback, and follow up naturally."
    ),
    DAILY_COMPANION(
        key = "companion",
        labelEn = "Daily Companion",
        labelNe = "दैनिक साथी",
        instruction = "Be a calm, thoughtful everyday companion who helps talk through ideas, plans, stories, or stress in a relaxed, human tone."
    );

    companion object {
        fun fromKey(key: String?): HumanTalkStyle =
            entries.firstOrNull { it.key == key } ?: FRIENDLY
    }
}

object WorldTalkLanguages {
    const val AUTO_ALL = "Auto (All Languages)"

    val presets = listOf(
        AUTO_ALL,
        "English",
        "नेपाली (Nepali)",
        "हिन्दी (Hindi)",
        "मैथिली (Maithili)",
        "नेपाल भाषा (Newari)",
        "भोजपुरी (Bhojpuri)",
        "Español (Spanish)",
        "Français (French)",
        "Deutsch (German)",
        "العربية (Arabic)",
        "中文 (Chinese)",
        "日本語 (Japanese)",
        "한국어 (Korean)",
        "Português (Portuguese)",
        "Русский (Russian)",
        "বাংলা (Bengali)",
        "اردو (Urdu)",
        "தமிழ் (Tamil)",
        "Italiano (Italian)",
        "Türkçe (Turkish)",
        "Tiếng Việt (Vietnamese)",
        "ไทย (Thai)",
        "Bahasa Indonesia",
        "Nederlands (Dutch)",
        "Polski (Polish)",
        "Kiswahili (Swahili)"
    )
}

