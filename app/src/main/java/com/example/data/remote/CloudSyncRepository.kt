package com.example.data.remote

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class CloudSyncRepository(context: Context) {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    private fun userDocRef(userId: String) =
        db.collection("users").document(userId)

    private fun translationsColRef(userId: String) =
        userDocRef(userId).collection("translations")

    suspend fun upsertUserProfile(
        user: FirebaseUser,
        defaultSourceLangCode: String,
        defaultTargetLangCode: String
    ): Result<UserProfile?> {
        val email = user.email?.trim().orEmpty()
        if (email.length < 3) {
            return Result.failure(
                IllegalStateException("Authenticated Google account does not have a valid email address.")
            )
        }
        val docRef = userDocRef(user.uid)
        val path = docRef.path
        return try {
            val existingSnap = docRef.get().await()
            val displayName = user.displayName?.trim()?.take(120).orEmpty()
            val photoUrl = user.photoUrl?.toString()?.trim()?.take(500).orEmpty()

            if (!existingSnap.exists()) {
                val createPayload = hashMapOf(
                    "userId" to user.uid,
                    "displayName" to displayName,
                    "email" to email.take(200),
                    "photoUrl" to photoUrl,
                    "sourceLangCode" to defaultSourceLangCode.take(16),
                    "targetLangCode" to defaultTargetLangCode.take(16),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
                Result.success(
                    UserProfile(
                        userId = user.uid,
                        displayName = displayName,
                        email = email.take(200),
                        photoUrl = photoUrl,
                        sourceLangCode = defaultSourceLangCode.take(16),
                        targetLangCode = defaultTargetLangCode.take(16)
                    )
                )
            } else {
                val existing = existingSnap.toObject(
                    UserProfile::class.java,
                    ServerTimestampBehavior.ESTIMATE
                )
                val updatePayload = hashMapOf<String, Any>(
                    "displayName" to displayName,
                    "email" to email.take(200),
                    "photoUrl" to photoUrl,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
                Result.success(existing)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> {
        val docRef = userDocRef(userId)
        return docRef.snapshots()
            .map { snapshot ->
                snapshot.toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                if (error is FirebaseFirestoreException &&
                    error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    Firebase.auth.currentUser == null
                ) {
                    emit(null)
                    return@catch
                }
                logFirestoreError(error, OperationType.GET, docRef.path)
            }
    }

    fun observeTranslations(userId: String): Flow<List<CloudTranslation>> {
        val colRef = translationsColRef(userId)
        return colRef
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc ->
                    doc.toObject(CloudTranslation::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }
            .catch { error ->
                if (error is FirebaseFirestoreException &&
                    error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    Firebase.auth.currentUser == null
                ) {
                    emit(emptyList())
                    return@catch
                }
                logFirestoreError(error, OperationType.LIST, colRef.path)
            }
    }

    suspend fun updateLanguagePreferences(
        userId: String,
        sourceLangCode: String,
        targetLangCode: String
    ): Result<Unit> {
        if (Firebase.auth.currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("User not authenticated"))
        }
        val docRef = userDocRef(userId)
        return try {
            val task = docRef.update(
                mapOf(
                    "sourceLangCode" to sourceLangCode.take(16),
                    "targetLangCode" to targetLangCode.take(16),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            task.addOnFailureListener { e ->
                logFirestoreError(e, OperationType.UPDATE, docRef.path)
            }
            withTimeoutOrNull(2500L) { task.await() }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveTranslation(
        userId: String,
        sourceText: String,
        translatedText: String,
        sourceLangCode: String,
        targetLangCode: String,
        starred: Boolean = false,
        conversationTurn: Boolean = false
    ): Result<String> {
        if (Firebase.auth.currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("User not authenticated"))
        }
        val cleanSource = sourceText.trim().take(5000)
        val cleanTranslated = translatedText.trim().take(5000)
        if (cleanSource.isEmpty() || cleanTranslated.isEmpty()) {
            return Result.failure(IllegalArgumentException("Translation text cannot be blank"))
        }

        val docRef = translationsColRef(userId).document()
        val payload = hashMapOf(
            "userId" to userId,
            "sourceText" to cleanSource,
            "translatedText" to cleanTranslated,
            "sourceLangCode" to sourceLangCode.take(16),
            "targetLangCode" to targetLangCode.take(16),
            "starred" to starred,
            "conversationTurn" to conversationTurn,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            val task = docRef.set(payload)
            task.addOnFailureListener { e ->
                logFirestoreError(e, OperationType.CREATE, docRef.path)
            }
            withTimeoutOrNull(2500L) { task.await() }
            Result.success(docRef.id)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setStarred(
        userId: String,
        translationId: String,
        starred: Boolean
    ): Result<Unit> {
        if (Firebase.auth.currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("User not authenticated"))
        }
        val docRef = translationsColRef(userId).document(translationId)
        return try {
            val task = docRef.update(
                mapOf(
                    "starred" to starred,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            task.addOnFailureListener { e ->
                logFirestoreError(e, OperationType.UPDATE, docRef.path)
            }
            withTimeoutOrNull(2500L) { task.await() }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteTranslation(
        userId: String,
        translationId: String
    ): Result<Unit> {
        if (Firebase.auth.currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("User not authenticated"))
        }
        val docRef = translationsColRef(userId).document(translationId)
        return try {
            val task = docRef.delete()
            task.addOnFailureListener { e ->
                logFirestoreError(e, OperationType.DELETE, docRef.path)
            }
            withTimeoutOrNull(2500L) { task.await() }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun clearUnstarredTranslations(
        userId: String,
        unstarredIds: List<String>
    ): Result<Unit> {
        if (Firebase.auth.currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("User not authenticated"))
        }
        if (unstarredIds.isEmpty()) return Result.success(Unit)
        val colRef = translationsColRef(userId)
        return try {
            val chunks = unstarredIds.chunked(450)
            for (chunk in chunks) {
                val batch = db.batch()
                for (id in chunk) {
                    batch.delete(colRef.document(id))
                }
                val task = batch.commit()
                task.addOnFailureListener { e ->
                    logFirestoreError(e, OperationType.DELETE, colRef.path)
                }
                withTimeoutOrNull(2500L) { task.await() }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFirestoreError(e, OperationType.DELETE, colRef.path)
            Result.failure(e)
        }
    }
}
