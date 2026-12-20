package com.example.data.model

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

data class SupportedLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val bcp47Locale: String
)

enum class PackDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED
}

data class LanguagePackItem(
    val language: SupportedLanguage,
    val status: PackDownloadStatus,
    val estimatedSizeMb: Int = 30
)

object LanguageCatalog {

    private val preferredBcp47ByCode = mapOf(
        "af" to "af-ZA",
        "ar" to "ar-SA",
        "be" to "be-BY",
        "bg" to "bg-BG",
        "bn" to "bn-IN",
        "ca" to "ca-ES",
        "cs" to "cs-CZ",
        "cy" to "cy-GB",
        "da" to "da-DK",
        "de" to "de-DE",
        "el" to "el-GR",
        "en" to "en-US",
        "eo" to "eo",
        "es" to "es-ES",
        "et" to "et-EE",
        "fa" to "fa-IR",
        "fi" to "fi-FI",
        "fr" to "fr-FR",
        "ga" to "ga-IE",
        "gl" to "gl-ES",
        "gu" to "gu-IN",
        "he" to "he-IL",
        "hi" to "hi-IN",
        "hr" to "hr-HR",
        "ht" to "ht-HT",
        "hu" to "hu-HU",
        "id" to "id-ID",
        "is" to "is-IS",
        "it" to "it-IT",
        "ja" to "ja-JP",
        "ka" to "ka-GE",
        "kn" to "kn-IN",
        "ko" to "ko-KR",
        "lt" to "lt-LT",
        "lv" to "lv-LV",
        "mk" to "mk-MK",
        "mr" to "mr-IN",
        "ms" to "ms-MY",
        "mt" to "mt-MT",
        "nl" to "nl-NL",
        "no" to "nb-NO",
        "pl" to "pl-PL",
        "pt" to "pt-BR",
        "ro" to "ro-RO",
        "ru" to "ru-RU",
        "sk" to "sk-SK",
        "sl" to "sl-SI",
        "sq" to "sq-AL",
        "sv" to "sv-SE",
        "sw" to "sw-KE",
        "ta" to "ta-IN",
        "te" to "te-IN",
        "th" to "th-TH",
        "tl" to "fil-PH",
        "tr" to "tr-TR",
        "uk" to "uk-UA",
        "ur" to "ur-PK",
        "vi" to "vi-VN",
        "zh" to "zh-CN"
    )

    private val customEnglishNames = mapOf(
        "ht" to "Haitian Creole",
        "no" to "Norwegian",
        "tl" to "Filipino (Tagalog)",
        "zh" to "Chinese"
    )

    val allLanguages: List<SupportedLanguage> by lazy {
        TranslateLanguage.getAllLanguages()
            .distinct()
            .map { code ->
                val locale = Locale.forLanguageTag(code)
                val english = customEnglishNames[code]
                    ?: locale.getDisplayLanguage(Locale.ENGLISH)
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }
                        .ifBlank { code.uppercase(Locale.ENGLISH) }
                val native = locale.getDisplayLanguage(locale)
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                    .ifBlank { english }
                SupportedLanguage(
                    code = code,
                    englishName = english,
                    nativeName = native,
                    bcp47Locale = preferredBcp47ByCode[code] ?: code
                )
            }
            .sortedBy { it.englishName }
    }

    private val byCode: Map<String, SupportedLanguage> by lazy {
        allLanguages.associateBy { it.code }
    }

    fun findByCode(code: String?): SupportedLanguage? {
        if (code.isNullOrBlank()) return null
        val normalized = TranslateLanguage.fromLanguageTag(code) ?: code.lowercase(Locale.ENGLISH)
        return byCode[normalized]
    }
}
