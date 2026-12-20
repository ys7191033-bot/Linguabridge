package com.example.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.LanguageCatalog
import com.example.data.model.LanguagePackItem
import com.example.data.model.PackDownloadStatus
import com.example.data.network.ConnectivityStatus
import com.example.data.network.NetworkMonitor
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.CloudTranslation
import com.example.data.repository.MlKitTranslationRepository
import com.example.data.repository.TranslationResult
import com.example.data.repository.UserPreferencesRepository
import com.example.data.repository.UserSettings
import com.example.voice.TtsPlaybackState
import com.example.voice.VoiceCaptureState
import com.example.voice.VoiceIoManager
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class SpeakerSide {
    OTHER_MOTHER_TONGUE,
    USER_CHOSEN
}

data class ConversationTurn(
    val id: String = UUID.randomUUID().toString(),
    val speakerSide: SpeakerSide,
    val sourceLangCode: String,
    val targetLangCode: String,
    val originalText: String,
    val translatedText: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class TranslateUiState(
    val sourceText: String = "",
    val translatedText: String = "",
    val resolvedSourceCode: String? = null,
    val wasAutoDetected: Boolean = false,
    val isTranslating: Boolean = false,
    val missingPackCodes: List<String> = emptyList(),
    val errorMessage: String? = null,
    val savedEntryId: String? = null,
    val isCurrentStarred: Boolean = false
)

data class ConverseUiState(
    val isTopFlipped: Boolean = false,
    val activeSpeaker: SpeakerSide? = null,
    val isTranslatingTurn: Boolean = false,
    val turns: List<ConversationTurn> = emptyList(),
    val missingPackCodes: List<String> = emptyList(),
    val errorMessage: String? = null
)

class LinguaViewModel(
    private val user: FirebaseUser,
    private val translationRepo: MlKitTranslationRepository,
    private val cloudSyncRepo: CloudSyncRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val networkMonitor: NetworkMonitor,
    private val voiceManager: VoiceIoManager
) : ViewModel() {

    private val userId: String = user.uid

    val settings: StateFlow<UserSettings> = prefsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val connectivity: StateFlow<ConnectivityStatus> = networkMonitor.status
    val downloadedCodes: StateFlow<Set<String>> = translationRepo.downloadedCodes
    val downloadingCodes: StateFlow<Set<String>> = translationRepo.downloadingCodes

    val packItems: StateFlow<List<LanguagePackItem>> = combine(
        translationRepo.downloadedCodes,
        translationRepo.downloadingCodes
    ) { downloaded, downloading ->
        LanguageCatalog.allLanguages.map { lang ->
            val status = when {
                downloading.contains(lang.code) -> PackDownloadStatus.DOWNLOADING
                downloaded.contains(lang.code) -> PackDownloadStatus.DOWNLOADED
                else -> PackDownloadStatus.NOT_DOWNLOADED
            }
            LanguagePackItem(language = lang, status = status)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LanguageCatalog.allLanguages.map {
            LanguagePackItem(it, PackDownloadStatus.NOT_DOWNLOADED)
        }
    )

    private val _historyItems = MutableStateFlow<List<CloudTranslation>>(emptyList())
    val historyItems: StateFlow<List<CloudTranslation>> = _historyItems.asStateFlow()

    val starredItems: StateFlow<List<CloudTranslation>> = _historyItems
        .map { items -> items.filter { it.starred } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val voiceCaptureState: StateFlow<VoiceCaptureState> = voiceManager.captureState
    val ttsState: StateFlow<TtsPlaybackState> = voiceManager.ttsState
    val ttsWarning: StateFlow<String?> = voiceManager.ttsWarning

    private val _translateState = MutableStateFlow(TranslateUiState())
    val translateState: StateFlow<TranslateUiState> = _translateState.asStateFlow()

    private val _converseState = MutableStateFlow(ConverseUiState())
    val converseState: StateFlow<ConverseUiState> = _converseState.asStateFlow()

    private val _packStatusMessage = MutableStateFlow<String?>(null)
    val packStatusMessage: StateFlow<String?> = _packStatusMessage.asStateFlow()

    private var debounceTranslateJob: Job? = null
    private var cloudSyncJob: Job? = null
    private var lastSavedSignature: String? = null

    init {
        viewModelScope.launch {
            translationRepo.refreshDownloadedModels()
        }
        viewModelScope.launch {
            val localSettings = prefsRepo.settingsFlow.first()
            val profileResult = cloudSyncRepo.upsertUserProfile(
                user = user,
                defaultSourceLangCode = localSettings.sourceLangCode,
                defaultTargetLangCode = localSettings.targetLangCode
            )
            profileResult.getOrNull()?.let { cloudProfile ->
                if (cloudProfile.sourceLangCode.isNotBlank() &&
                    cloudProfile.targetLangCode.isNotBlank() &&
                    (cloudProfile.sourceLangCode != localSettings.sourceLangCode ||
                        cloudProfile.targetLangCode != localSettings.targetLangCode)
                ) {
                    prefsRepo.setTranslateLanguages(
                        cloudProfile.sourceLangCode,
                        cloudProfile.targetLangCode
                    )
                }
            }
        }
        startCloudHistorySync()
    }

    private fun startCloudHistorySync() {
        cloudSyncJob?.cancel()
        cloudSyncJob = viewModelScope.launch {
            cloudSyncRepo.observeTranslations(userId).collect { items ->
                _historyItems.value = items
            }
        }
    }

    fun prepareForSignOut() {
        debounceTranslateJob?.cancel()
        cloudSyncJob?.cancel()
        cloudSyncJob = null
        voiceManager.cancelListening()
        voiceManager.stopSpeaking()
    }

    // --- Translate Tab Actions ---

    fun onSourceTextChanged(newText: String) {
        _translateState.update {
            it.copy(
                sourceText = newText,
                errorMessage = null,
                missingPackCodes = emptyList(),
                isCurrentStarred = false,
                savedEntryId = null
            )
        }
        debounceTranslateJob?.cancel()
        if (newText.isBlank()) {
            _translateState.update {
                it.copy(
                    translatedText = "",
                    resolvedSourceCode = null,
                    wasAutoDetected = false,
                    isTranslating = false
                )
            }
            return
        }
        debounceTranslateJob = viewModelScope.launch {
            delay(450L)
            executeTranslation(saveToHistory = false)
        }
    }

    fun translateNow() {
        debounceTranslateJob?.cancel()
        viewModelScope.launch {
            executeTranslation(saveToHistory = true)
        }
    }

    fun clearTranslateInput() {
        debounceTranslateJob?.cancel()
        voiceManager.stopSpeaking()
        _translateState.value = TranslateUiState()
    }

    fun setTranslateSourceLanguage(code: String) {
        val currentTarget = settings.value.targetLangCode
        viewModelScope.launch {
            val resolvedTarget = if (code != UserPreferencesRepository.AUTO_DETECT_CODE && code == currentTarget) {
                val previousSource = settings.value.sourceLangCode
                if (previousSource == UserPreferencesRepository.AUTO_DETECT_CODE) {
                    if (code == "en") "es" else "en"
                } else {
                    previousSource
                }
            } else {
                currentTarget
            }
            prefsRepo.setTranslateLanguages(code, resolvedTarget)
            cloudSyncRepo.updateLanguagePreferences(userId, code, resolvedTarget)
            if (_translateState.value.sourceText.isNotBlank()) {
                executeTranslation(saveToHistory = false)
            }
        }
    }

    fun setTranslateTargetLanguage(code: String) {
        val currentSource = settings.value.sourceLangCode
        viewModelScope.launch {
            val newSource: String
            val newTarget: String
            if (code == currentSource) {
                newSource = settings.value.targetLangCode
                newTarget = code
            } else {
                newSource = currentSource
                newTarget = code
            }
            prefsRepo.setTranslateLanguages(newSource, newTarget)
            cloudSyncRepo.updateLanguagePreferences(userId, newSource, newTarget)
            if (_translateState.value.sourceText.isNotBlank()) {
                executeTranslation(saveToHistory = false)
            }
        }
    }

    fun swapTranslateLanguages() {
        val current = settings.value
        val resolvedSource = _translateState.value.resolvedSourceCode
        val newTarget = if (current.sourceLangCode == UserPreferencesRepository.AUTO_DETECT_CODE) {
            resolvedSource ?: if (current.targetLangCode == "en") "es" else "en"
        } else {
            current.sourceLangCode
        }
        val newSource = current.targetLangCode
        val previousOutput = _translateState.value.translatedText

        viewModelScope.launch {
            prefsRepo.setTranslateLanguages(newSource, newTarget)
            cloudSyncRepo.updateLanguagePreferences(userId, newSource, newTarget)
            if (previousOutput.isNotBlank()) {
                _translateState.update {
                    it.copy(
                        sourceText = previousOutput,
                        translatedText = "",
                        resolvedSourceCode = newSource,
                        wasAutoDetected = false,
                        errorMessage = null,
                        missingPackCodes = emptyList(),
                        savedEntryId = null,
                        isCurrentStarred = false
                    )
                }
                executeTranslation(saveToHistory = false)
            }
        }
    }

    fun startTranslateVoiceDictation() {
        val current = settings.value
        val bcp47 = if (current.sourceLangCode == UserPreferencesRepository.AUTO_DETECT_CODE) {
            null
        } else {
            LanguageCatalog.findByCode(current.sourceLangCode)?.bcp47Locale
        }
        val preferOffline = current.offlineOnlyMode || !connectivity.value.isOnline
        voiceManager.startListening(
            sessionTag = "translate_dictation",
            bcp47Locale = bcp47,
            preferOffline = preferOffline
        ) { spokenText ->
            _translateState.update {
                it.copy(
                    sourceText = spokenText,
                    errorMessage = null,
                    missingPackCodes = emptyList(),
                    savedEntryId = null,
                    isCurrentStarred = false
                )
            }
            viewModelScope.launch {
                executeTranslation(saveToHistory = true)
            }
        }
    }

    fun speakTranslateSource() {
        val state = _translateState.value
        val code = state.resolvedSourceCode
            ?: settings.value.sourceLangCode.takeIf { it != UserPreferencesRepository.AUTO_DETECT_CODE }
            ?: return
        val locale = LanguageCatalog.findByCode(code)?.bcp47Locale ?: code
        voiceManager.speak(
            text = state.sourceText,
            bcp47Locale = locale,
            speechRate = settings.value.speechRate,
            utteranceId = "translate_source"
        )
    }

    fun speakTranslateOutput() {
        val state = _translateState.value
        if (state.translatedText.isBlank()) return
        val code = settings.value.targetLangCode
        val locale = LanguageCatalog.findByCode(code)?.bcp47Locale ?: code
        voiceManager.speak(
            text = state.translatedText,
            bcp47Locale = locale,
            speechRate = settings.value.speechRate,
            utteranceId = "translate_output"
        )
    }

    fun toggleStarCurrentTranslation() {
        val state = _translateState.value
        if (state.translatedText.isBlank() || state.sourceText.isBlank()) return
        viewModelScope.launch {
            val existingId = state.savedEntryId
            if (existingId != null) {
                val newStarred = !state.isCurrentStarred
                cloudSyncRepo.setStarred(userId, existingId, newStarred)
                _translateState.update { it.copy(isCurrentStarred = newStarred) }
            } else {
                val sourceCode = state.resolvedSourceCode
                    ?: settings.value.sourceLangCode.takeIf { it != UserPreferencesRepository.AUTO_DETECT_CODE }
                    ?: "en"
                val saveRes = cloudSyncRepo.saveTranslation(
                    userId = userId,
                    sourceText = state.sourceText.trim(),
                    translatedText = state.translatedText.trim(),
                    sourceLangCode = sourceCode,
                    targetLangCode = settings.value.targetLangCode,
                    starred = true,
                    conversationTurn = false
                )
                saveRes.getOrNull()?.let { docId ->
                    _translateState.update {
                        it.copy(savedEntryId = docId, isCurrentStarred = true)
                    }
                }
            }
        }
    }

    fun downloadMissingTranslatePacks() {
        val missing = _translateState.value.missingPackCodes
        if (missing.isEmpty()) return
        viewModelScope.launch {
            _translateState.update { it.copy(isTranslating = true, errorMessage = null) }
            val requireWifi = settings.value.wifiOnlyDownloads
            var failureMessage: String? = null
            for (code in missing) {
                val res = translationRepo.downloadLanguagePack(code, requireWifi)
                if (res.isFailure) {
                    failureMessage = res.exceptionOrNull()?.localizedMessage
                        ?: "Failed to download language pack."
                    break
                }
            }
            if (failureMessage != null) {
                _translateState.update {
                    it.copy(isTranslating = false, errorMessage = failureMessage)
                }
            } else {
                executeTranslation(saveToHistory = true)
            }
        }
    }

    private suspend fun executeTranslation(saveToHistory: Boolean) {
        val currentText = _translateState.value.sourceText
        if (currentText.isBlank()) return

        val currentSettings = settings.value
        val allowAutoDownload = !currentSettings.offlineOnlyMode && connectivity.value.isOnline

        _translateState.update {
            it.copy(isTranslating = true, errorMessage = null, missingPackCodes = emptyList())
        }

        when (
            val result = translationRepo.translate(
                text = currentText,
                sourceCodeOrAuto = currentSettings.sourceLangCode,
                targetCode = currentSettings.targetLangCode,
                allowAutoDownload = allowAutoDownload,
                requireWifiForDownload = currentSettings.wifiOnlyDownloads,
                isOfflineOnly = currentSettings.offlineOnlyMode
            )
        ) {
            is TranslationResult.Success -> {
                var savedId = _translateState.value.savedEntryId
                val signature = "${result.resolvedSourceCode}->${result.targetCode}:${currentText.trim()}"
                if (saveToHistory && signature != lastSavedSignature) {
                    val saveRes = cloudSyncRepo.saveTranslation(
                        userId = userId,
                        sourceText = currentText.trim(),
                        translatedText = result.translatedText,
                        sourceLangCode = result.resolvedSourceCode,
                        targetLangCode = result.targetCode,
                        starred = false,
                        conversationTurn = false
                    )
                    saveRes.getOrNull()?.let { docId ->
                        savedId = docId
                        lastSavedSignature = signature
                    }
                }
                _translateState.update {
                    it.copy(
                        translatedText = result.translatedText,
                        resolvedSourceCode = result.resolvedSourceCode,
                        wasAutoDetected = result.wasAutoDetected,
                        isTranslating = false,
                        missingPackCodes = emptyList(),
                        errorMessage = null,
                        savedEntryId = savedId
                    )
                }
            }

            is TranslationResult.MissingPacks -> {
                val missingNames = result.missingCodes.mapNotNull {
                    LanguageCatalog.findByCode(it)?.englishName
                }.joinToString(" & ")
                val offlineHint = if (currentSettings.offlineOnlyMode || !connectivity.value.isOnline) {
                    "Offline pack required for $missingNames. Connect to internet to download."
                } else {
                    "Download offline pack ($missingNames) to translate."
                }
                _translateState.update {
                    it.copy(
                        isTranslating = false,
                        resolvedSourceCode = result.resolvedSourceCode,
                        wasAutoDetected = result.wasAutoDetected,
                        missingPackCodes = result.missingCodes,
                        errorMessage = offlineHint
                    )
                }
            }

            is TranslationResult.UndetectedLanguage -> {
                _translateState.update {
                    it.copy(
                        isTranslating = false,
                        errorMessage = "Could not automatically detect the language. Select the source language manually."
                    )
                }
            }

            is TranslationResult.Error -> {
                _translateState.update {
                    it.copy(isTranslating = false, errorMessage = result.message)
                }
            }
        }
    }

    // --- Converse (Mother-Tongue Voice-to-Voice) Actions ---

    fun toggleTopPanelFlip() {
        _converseState.update { it.copy(isTopFlipped = !it.isTopFlipped) }
    }

    fun setConverseLanguage(side: SpeakerSide, code: String) {
        val current = settings.value
        viewModelScope.launch {
            when (side) {
                SpeakerSide.OTHER_MOTHER_TONGUE -> {
                    val userCode = if (code == current.converseUserLangCode) {
                        current.converseOtherLangCode
                    } else {
                        current.converseUserLangCode
                    }
                    prefsRepo.setConverseLanguages(code, userCode)
                }

                SpeakerSide.USER_CHOSEN -> {
                    val otherCode = if (code == current.converseOtherLangCode) {
                        current.converseUserLangCode
                    } else {
                        current.converseOtherLangCode
                    }
                    prefsRepo.setConverseLanguages(otherCode, code)
                }
            }
            _converseState.update { it.copy(errorMessage = null, missingPackCodes = emptyList()) }
        }
    }

    fun swapConverseLanguages() {
        val current = settings.value
        viewModelScope.launch {
            prefsRepo.setConverseLanguages(
                otherCode = current.converseUserLangCode,
                userCode = current.converseOtherLangCode
            )
        }
    }

    fun startConverseListening(side: SpeakerSide) {
        val current = settings.value
        val sourceCode = when (side) {
            SpeakerSide.OTHER_MOTHER_TONGUE -> current.converseOtherLangCode
            SpeakerSide.USER_CHOSEN -> current.converseUserLangCode
        }
        val bcp47 = LanguageCatalog.findByCode(sourceCode)?.bcp47Locale ?: sourceCode
        val preferOffline = current.offlineOnlyMode || !connectivity.value.isOnline

        _converseState.update {
            it.copy(
                activeSpeaker = side,
                errorMessage = null,
                missingPackCodes = emptyList()
            )
        }

        voiceManager.startListening(
            sessionTag = side.name,
            bcp47Locale = bcp47,
            preferOffline = preferOffline
        ) { spokenText ->
            processConverseTurn(side, spokenText)
        }
    }

    fun submitConverseTextTurn(side: SpeakerSide, text: String) {
        if (text.isBlank()) return
        processConverseTurn(side, text.trim())
    }

    private fun processConverseTurn(side: SpeakerSide, spokenText: String) {
        val current = settings.value
        val sourceCode = if (side == SpeakerSide.OTHER_MOTHER_TONGUE) {
            current.converseOtherLangCode
        } else {
            current.converseUserLangCode
        }
        val targetCode = if (side == SpeakerSide.OTHER_MOTHER_TONGUE) {
            current.converseUserLangCode
        } else {
            current.converseOtherLangCode
        }

        viewModelScope.launch {
            _converseState.update {
                it.copy(
                    activeSpeaker = side,
                    isTranslatingTurn = true,
                    errorMessage = null,
                    missingPackCodes = emptyList()
                )
            }

            val allowAutoDownload = !current.offlineOnlyMode && connectivity.value.isOnline
            when (
                val result = translationRepo.translate(
                    text = spokenText,
                    sourceCodeOrAuto = sourceCode,
                    targetCode = targetCode,
                    allowAutoDownload = allowAutoDownload,
                    requireWifiForDownload = current.wifiOnlyDownloads,
                    isOfflineOnly = current.offlineOnlyMode
                )
            ) {
                is TranslationResult.Success -> {
                    val turn = ConversationTurn(
                        speakerSide = side,
                        sourceLangCode = result.resolvedSourceCode,
                        targetLangCode = result.targetCode,
                        originalText = spokenText,
                        translatedText = result.translatedText
                    )
                    _converseState.update {
                        it.copy(
                            isTranslatingTurn = false,
                            turns = listOf(turn) + it.turns,
                            errorMessage = null
                        )
                    }
                    cloudSyncRepo.saveTranslation(
                        userId = userId,
                        sourceText = spokenText,
                        translatedText = result.translatedText,
                        sourceLangCode = result.resolvedSourceCode,
                        targetLangCode = result.targetCode,
                        starred = false,
                        conversationTurn = true
                    )
                    if (current.autoSpeakConversation) {
                        val targetLocale =
                            LanguageCatalog.findByCode(result.targetCode)?.bcp47Locale ?: result.targetCode
                        voiceManager.speak(
                            text = result.translatedText,
                            bcp47Locale = targetLocale,
                            speechRate = current.speechRate,
                            utteranceId = turn.id
                        )
                    }
                }

                is TranslationResult.MissingPacks -> {
                    val missingNames = result.missingCodes.mapNotNull {
                        LanguageCatalog.findByCode(it)?.englishName
                    }.joinToString(" & ")
                    _converseState.update {
                        it.copy(
                            isTranslatingTurn = false,
                            missingPackCodes = result.missingCodes,
                            errorMessage = "Offline pack needed for $missingNames."
                        )
                    }
                }

                is TranslationResult.UndetectedLanguage -> {
                    _converseState.update {
                        it.copy(
                            isTranslatingTurn = false,
                            errorMessage = "Could not identify the spoken language."
                        )
                    }
                }

                is TranslationResult.Error -> {
                    _converseState.update {
                        it.copy(
                            isTranslatingTurn = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun speakConversationTurn(turn: ConversationTurn) {
        val locale = LanguageCatalog.findByCode(turn.targetLangCode)?.bcp47Locale
            ?: turn.targetLangCode
        voiceManager.speak(
            text = turn.translatedText,
            bcp47Locale = locale,
            speechRate = settings.value.speechRate,
            utteranceId = turn.id
        )
    }

    fun clearConversation() {
        voiceManager.cancelListening()
        voiceManager.stopSpeaking()
        _converseState.update {
            it.copy(turns = emptyList(), errorMessage = null, missingPackCodes = emptyList())
        }
    }

    fun downloadMissingConversePacks() {
        val missing = _converseState.value.missingPackCodes
        if (missing.isEmpty()) return
        viewModelScope.launch {
            _converseState.update { it.copy(isTranslatingTurn = true, errorMessage = null) }
            val requireWifi = settings.value.wifiOnlyDownloads
            var failure: String? = null
            for (code in missing) {
                val res = translationRepo.downloadLanguagePack(code, requireWifi)
                if (res.isFailure) {
                    failure = res.exceptionOrNull()?.localizedMessage ?: "Download failed."
                    break
                }
            }
            _converseState.update {
                it.copy(
                    isTranslatingTurn = false,
                    missingPackCodes = if (failure == null) emptyList() else missing,
                    errorMessage = failure
                )
            }
        }
    }

    // --- Voice / Settings / Offline Packs / History ---

    fun stopVoiceListening() = voiceManager.stopListening()
    fun cancelVoiceListening() = voiceManager.cancelListening()
    fun clearVoiceError() = voiceManager.clearCaptureError()
    fun stopSpeaking() = voiceManager.stopSpeaking()
    fun clearTtsWarning() = voiceManager.clearTtsWarning()

    fun toggleAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoSpeakConversation(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefsRepo.setSpeechRate(rate) }
    }

    fun toggleWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setWifiOnlyDownloads(enabled) }
    }

    fun toggleOfflineOnlyMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOfflineOnlyMode(enabled) }
    }

    fun downloadLanguagePack(code: String) {
        if (!connectivity.value.isOnline) {
            _packStatusMessage.value = "Connect to Wi-Fi or mobile data to download offline packs."
            return
        }
        if (settings.value.wifiOnlyDownloads && !connectivity.value.isWifi) {
            _packStatusMessage.value = "Wi-Fi-only downloads are enabled. Connect to Wi-Fi or turn off the restriction."
            return
        }
        viewModelScope.launch {
            _packStatusMessage.value = null
            val res = translationRepo.downloadLanguagePack(code, settings.value.wifiOnlyDownloads)
            if (res.isFailure) {
                _packStatusMessage.value = res.exceptionOrNull()?.localizedMessage
                    ?: "Could not download language pack."
            }
        }
    }

    fun deleteLanguagePack(code: String) {
        viewModelScope.launch {
            val res = translationRepo.deleteLanguagePack(code)
            if (res.isFailure) {
                _packStatusMessage.value = res.exceptionOrNull()?.localizedMessage
                    ?: "Could not remove language pack."
            }
        }
    }

    fun clearPackStatusMessage() {
        _packStatusMessage.value = null
    }

    fun toggleHistoryStar(item: CloudTranslation) {
        viewModelScope.launch {
            cloudSyncRepo.setStarred(userId, item.id, !item.starred)
        }
    }

    fun deleteHistoryItem(id: String) {
        viewModelScope.launch {
            cloudSyncRepo.deleteTranslation(userId, id)
        }
    }

    fun clearUnstarredHistory() {
        val unstarredIds = _historyItems.value.filter { !it.starred && it.id.isNotBlank() }.map { it.id }
        if (unstarredIds.isEmpty()) return
        viewModelScope.launch {
            cloudSyncRepo.clearUnstarredTranslations(userId, unstarredIds)
        }
    }

    fun speakHistoryItem(item: CloudTranslation) {
        val locale = LanguageCatalog.findByCode(item.targetLangCode)?.bcp47Locale
            ?: item.targetLangCode
        voiceManager.speak(
            text = item.translatedText,
            bcp47Locale = locale,
            speechRate = settings.value.speechRate,
            utteranceId = "history_${item.id}"
        )
    }

    fun loadHistoryItemIntoTranslator(item: CloudTranslation) {
        viewModelScope.launch {
            prefsRepo.setTranslateLanguages(item.sourceLangCode, item.targetLangCode)
            cloudSyncRepo.updateLanguagePreferences(userId, item.sourceLangCode, item.targetLangCode)
            _translateState.value = TranslateUiState(
                sourceText = item.sourceText,
                translatedText = item.translatedText,
                resolvedSourceCode = item.sourceLangCode,
                wasAutoDetected = false,
                isTranslating = false,
                savedEntryId = item.id,
                isCurrentStarred = item.starred
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        cloudSyncJob?.cancel()
        translationRepo.close()
        voiceManager.release()
    }

    companion object {
        fun provideFactory(
            application: Application,
            user: FirebaseUser
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LinguaViewModel(
                    user = user,
                    translationRepo = MlKitTranslationRepository(),
                    cloudSyncRepo = CloudSyncRepository(application),
                    prefsRepo = UserPreferencesRepository(application),
                    networkMonitor = NetworkMonitor(application),
                    voiceManager = VoiceIoManager(application)
                ) as T
            }
        }
    }
}
