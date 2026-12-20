package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "linguabridge_prefs")

data class UserSettings(
    val sourceLangCode: String = AUTO_DETECT_CODE,
    val targetLangCode: String = "es",
    val converseOtherLangCode: String = "hi",
    val converseUserLangCode: String = "en",
    val wifiOnlyDownloads: Boolean = false,
    val autoSpeakConversation: Boolean = true,
    val speechRate: Float = 1.0f,
    val offlineOnlyMode: Boolean = false
) {
    companion object {
        const val AUTO_DETECT_CODE = "auto"
    }
}

class UserPreferencesRepository(private val context: Context) {

    companion object {
        const val AUTO_DETECT_CODE = UserSettings.AUTO_DETECT_CODE
    }

    private object Keys {
        val SOURCE_LANG = stringPreferencesKey("source_lang")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val CONVERSE_OTHER_LANG = stringPreferencesKey("converse_other_lang")
        val CONVERSE_USER_LANG = stringPreferencesKey("converse_user_lang")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_conversation")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_only_mode")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            sourceLangCode = prefs[Keys.SOURCE_LANG] ?: UserSettings.AUTO_DETECT_CODE,
            targetLangCode = prefs[Keys.TARGET_LANG] ?: "es",
            converseOtherLangCode = prefs[Keys.CONVERSE_OTHER_LANG] ?: "hi",
            converseUserLangCode = prefs[Keys.CONVERSE_USER_LANG] ?: "en",
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            autoSpeakConversation = prefs[Keys.AUTO_SPEAK] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            offlineOnlyMode = prefs[Keys.OFFLINE_ONLY] ?: false
        )
    }

    suspend fun setTranslateLanguages(sourceCode: String, targetCode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SOURCE_LANG] = sourceCode
            prefs[Keys.TARGET_LANG] = targetCode
        }
    }

    suspend fun setConverseLanguages(otherCode: String, userCode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CONVERSE_OTHER_LANG] = otherCode
            prefs[Keys.CONVERSE_USER_LANG] = userCode
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setAutoSpeakConversation(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.dataStore.edit { it[Keys.SPEECH_RATE] = rate }
    }

    suspend fun setOfflineOnlyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OFFLINE_ONLY] = enabled }
    }
}
