package com.example.data.repository

import com.example.data.model.LanguageCatalog
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface TranslationResult {
    data class Success(
        val translatedText: String,
        val resolvedSourceCode: String,
        val targetCode: String,
        val wasAutoDetected: Boolean,
        val usedOfflineModels: Boolean
    ) : TranslationResult

    data class MissingPacks(
        val missingCodes: List<String>,
        val resolvedSourceCode: String,
        val wasAutoDetected: Boolean
    ) : TranslationResult

    data object UndetectedLanguage : TranslationResult

    data class Error(val message: String) : TranslationResult
}

class MlKitTranslationRepository {

    private val modelManager: RemoteModelManager = RemoteModelManager.getInstance()

    private val languageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.35f)
                .build()
        )
    }

    private val translatorCache = mutableMapOf<Pair<String, String>, Translator>()

    private val _downloadedCodes = MutableStateFlow<Set<String>>(emptySet())
    val downloadedCodes: StateFlow<Set<String>> = _downloadedCodes.asStateFlow()

    private val _downloadingCodes = MutableStateFlow<Set<String>>(emptySet())
    val downloadingCodes: StateFlow<Set<String>> = _downloadingCodes.asStateFlow()

    suspend fun refreshDownloadedModels(): Set<String> {
        return runCatching {
            val models = modelManager
                .getDownloadedModels(TranslateRemoteModel::class.java)
                .awaitResult()
            val codes = models.map { it.language }.toSet()
            _downloadedCodes.value = codes
            codes
        }.getOrElse { _downloadedCodes.value }
    }

    suspend fun downloadLanguagePack(
        langCode: String,
        requireWifi: Boolean
    ): Result<Unit> {
        val canonical = TranslateLanguage.fromLanguageTag(langCode) ?: langCode
        _downloadingCodes.update { it + canonical }
        return try {
            val model = TranslateRemoteModel.Builder(canonical).build()
            val conditions = DownloadConditions.Builder().apply {
                if (requireWifi) requireWifi()
            }.build()
            modelManager.download(model, conditions).awaitResult()
            refreshDownloadedModels()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _downloadingCodes.update { it - canonical }
        }
    }

    suspend fun deleteLanguagePack(langCode: String): Result<Unit> {
        val canonical = TranslateLanguage.fromLanguageTag(langCode) ?: langCode
        return try {
            val model = TranslateRemoteModel.Builder(canonical).build()
            modelManager.deleteDownloadedModel(model).awaitResult()
            refreshDownloadedModels()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun detectLanguageCode(text: String): String? {
        if (text.isBlank()) return null
        return runCatching {
            val tag = languageIdentifier.identifyLanguage(text).awaitResult()
            if (tag == "und") {
                null
            } else {
                val mlKitCode = TranslateLanguage.fromLanguageTag(tag)
                if (mlKitCode != null && LanguageCatalog.findByCode(mlKitCode) != null) {
                    mlKitCode
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    suspend fun translate(
        text: String,
        sourceCodeOrAuto: String,
        targetCode: String,
        allowAutoDownload: Boolean,
        requireWifiForDownload: Boolean,
        isOfflineOnly: Boolean
    ): TranslationResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return TranslationResult.Error("Enter or speak text to translate.")
        }

        val wasAutoDetected = sourceCodeOrAuto == UserPreferencesRepository.AUTO_DETECT_CODE
        val resolvedSource = if (wasAutoDetected) {
            detectLanguageCode(trimmed) ?: return TranslationResult.UndetectedLanguage
        } else {
            TranslateLanguage.fromLanguageTag(sourceCodeOrAuto) ?: sourceCodeOrAuto
        }

        val resolvedTarget = TranslateLanguage.fromLanguageTag(targetCode) ?: targetCode

        if (resolvedSource == resolvedTarget) {
            return TranslationResult.Success(
                translatedText = trimmed,
                resolvedSourceCode = resolvedSource,
                targetCode = resolvedTarget,
                wasAutoDetected = wasAutoDetected,
                usedOfflineModels = true
            )
        }

        val downloaded = refreshDownloadedModels()
        val actualMissing = listOf(resolvedSource, resolvedTarget)
            .distinct()
            .filter { !downloaded.contains(it) }

        if (actualMissing.isNotEmpty() && (!allowAutoDownload || isOfflineOnly)) {
            return TranslationResult.MissingPacks(
                missingCodes = actualMissing,
                resolvedSourceCode = resolvedSource,
                wasAutoDetected = wasAutoDetected
            )
        }

        return try {
            val translator = getOrCreateTranslator(resolvedSource, resolvedTarget)
            if (actualMissing.isNotEmpty()) {
                _downloadingCodes.update { it + actualMissing }
                try {
                    val conditions = DownloadConditions.Builder().apply {
                        if (requireWifiForDownload) requireWifi()
                    }.build()
                    translator.downloadModelIfNeeded(conditions).awaitResult()
                    refreshDownloadedModels()
                } finally {
                    _downloadingCodes.update { it - actualMissing.toSet() }
                }
            }
            val output = translator.translate(trimmed).awaitResult()
            TranslationResult.Success(
                translatedText = output,
                resolvedSourceCode = resolvedSource,
                targetCode = resolvedTarget,
                wasAutoDetected = wasAutoDetected,
                usedOfflineModels = true
            )
        } catch (e: Exception) {
            TranslationResult.Error(
                e.localizedMessage ?: "On-device translation failed. Check offline language packs."
            )
        }
    }

    private fun getOrCreateTranslator(sourceCode: String, targetCode: String): Translator {
        val key = sourceCode to targetCode
        return synchronized(translatorCache) {
            translatorCache.getOrPut(key) {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(sourceCode)
                    .setTargetLanguage(targetCode)
                    .build()
                Translation.getClient(options)
            }
        }
    }

    fun close() {
        synchronized(translatorCache) {
            translatorCache.values.forEach { runCatching { it.close() } }
            translatorCache.clear()
        }
        runCatching { languageIdentifier.close() }
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exception ->
        if (cont.isActive) cont.resumeWithException(exception)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
