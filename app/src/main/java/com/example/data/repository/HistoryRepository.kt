package com.example.data.repository

import com.example.data.local.TranslationDao
import com.example.data.local.TranslationEntity
import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val dao: TranslationDao) {
    val allTranslations: Flow<List<TranslationEntity>> = dao.observeAll()
    val starredTranslations: Flow<List<TranslationEntity>> = dao.observeStarred()

    suspend fun saveTranslation(
        sourceText: String,
        translatedText: String,
        sourceLangCode: String,
        targetLangCode: String,
        isConversationTurn: Boolean = false
    ): Long {
        return dao.insert(
            TranslationEntity(
                sourceText = sourceText,
                translatedText = translatedText,
                sourceLangCode = sourceLangCode,
                targetLangCode = targetLangCode,
                isConversationTurn = isConversationTurn
            )
        )
    }

    suspend fun setStarred(id: Long, starred: Boolean) {
        dao.updateStarred(id, starred)
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearHistory() {
        dao.clearUnstarred()
    }
}
