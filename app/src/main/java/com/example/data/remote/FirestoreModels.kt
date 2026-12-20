package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val sourceLangCode: String = "auto",
    val targetLangCode: String = "es",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudTranslation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceText: String = "",
    val translatedText: String = "",
    val sourceLangCode: String = "en",
    val targetLangCode: String = "es",
    val starred: Boolean = false,
    val conversationTurn: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun timestampMillis(): Long {
        return (createdAt ?: updatedAt)?.toDate()?.time ?: System.currentTimeMillis()
    }
}
