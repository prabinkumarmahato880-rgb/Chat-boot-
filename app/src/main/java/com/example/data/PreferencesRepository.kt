package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.ThemeMode
import com.example.model.VoiceOption
import com.example.model.WorldTalkLanguages
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "smartai_prefs")

data class GuestSessionData(
    val guestId: String = "",
    val isActive: Boolean = false,
    val startedAtMillis: Long = 0L
) {
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        PreferencesRepository.remainingMillis(startedAtMillis, nowMillis)

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        startedAtMillis > 0L && remainingMillis(nowMillis) <= 0L
}

class PreferencesRepository(private val context: Context) {
    companion object {
        const val GUEST_TRIAL_DURATION_MS = 30L * 60L * 1000L // 30 minutes

        fun remainingMillis(startedAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): Long {
            if (startedAtMillis <= 0L) return GUEST_TRIAL_DURATION_MS
            return (startedAtMillis + GUEST_TRIAL_DURATION_MS - nowMillis).coerceAtLeast(0L)
        }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("app_language")
        val VOICE = stringPreferencesKey("voice_option")
        val HANDS_FREE = booleanPreferencesKey("hands_free")
        val GUEST_ID = stringPreferencesKey("guest_id")
        val GUEST_ACTIVE = booleanPreferencesKey("guest_active")
        val GUEST_STARTED_AT = longPreferencesKey("guest_started_at")
        val TEXT_TALK_LANGUAGE = stringPreferencesKey("text_talk_language")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        ThemeMode.fromKey(prefs[Keys.THEME_MODE])
    }

    val language: Flow<AppLanguage> = context.dataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[Keys.LANGUAGE])
    }

    val voiceOption: Flow<VoiceOption> = context.dataStore.data.map { prefs ->
        VoiceOption.fromId(prefs[Keys.VOICE])
    }

    val handsFreeMode: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.HANDS_FREE] ?: true
    }

    val guestSession: Flow<GuestSessionData> = context.dataStore.data.map { prefs ->
        GuestSessionData(
            guestId = prefs[Keys.GUEST_ID].orEmpty(),
            isActive = prefs[Keys.GUEST_ACTIVE] ?: false,
            startedAtMillis = prefs[Keys.GUEST_STARTED_AT] ?: 0L
        )
    }

    val textTalkLanguage: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.TEXT_TALK_LANGUAGE]?.takeIf { it.isNotBlank() } ?: WorldTalkLanguages.AUTO_ALL
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setVoiceOption(voice: VoiceOption) {
        context.dataStore.edit { it[Keys.VOICE] = voice.id }
    }

    suspend fun setHandsFreeMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HANDS_FREE] = enabled }
    }

    suspend fun setTextTalkLanguage(languageName: String) {
        context.dataStore.edit {
            it[Keys.TEXT_TALK_LANGUAGE] = languageName.trim().ifBlank { WorldTalkLanguages.AUTO_ALL }
        }
    }

    suspend fun startOrResumeGuestSession(): GuestSessionData {
        var result = GuestSessionData()
        context.dataStore.edit { prefs ->
            val existingId = prefs[Keys.GUEST_ID]?.takeIf { it.isNotBlank() }
                ?: "guest_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
            val existingStart = prefs[Keys.GUEST_STARTED_AT] ?: 0L
            val startedAt = if (existingStart > 0L) existingStart else System.currentTimeMillis()
            prefs[Keys.GUEST_ID] = existingId
            prefs[Keys.GUEST_STARTED_AT] = startedAt
            prefs[Keys.GUEST_ACTIVE] = true
            result = GuestSessionData(
                guestId = existingId,
                isActive = true,
                startedAtMillis = startedAt
            )
        }
        return result
    }

    suspend fun exitGuestSession() {
        context.dataStore.edit { prefs ->
            prefs[Keys.GUEST_ACTIVE] = false
        }
    }
}
