package com.example.data.remote

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface SignInOutcome {
    data class Success(val user: FirebaseUser) : SignInOutcome
    data object Cancelled : SignInOutcome
    data class Error(val message: String) : SignInOutcome
}

tailrec fun Context?.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

object GoogleAuthHelper {

    suspend fun signInWithGoogleInteractive(context: Context): SignInOutcome {
        val activity = context.findActivity()
            ?: return SignInOutcome.Error("Unable to find host Activity for Google Sign-In.")
        val credentialManager = CredentialManager.create(activity)
        val signInOption = GetSignInWithGoogleOption.Builder(
            context.getString(R.string.default_web_client_id)
        ).build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                val signedInUser = authResult.user
                    ?: return SignInOutcome.Error("Google Sign-In completed, but no user profile was returned.")
                SignInOutcome.Success(signedInUser)
            } else {
                SignInOutcome.Error("Unsupported credential type returned by Google.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "User cancelled Google Sign-In", e)
            SignInOutcome.Cancelled
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google credentials found on device", e)
            SignInOutcome.Error(
                "No Google account available on this device. Add a Gmail account in Android Settings and try again."
            )
        } catch (e: GoogleIdTokenParsingException) {
            Log.e("Auth", "Invalid Google ID token", e)
            SignInOutcome.Error("Could not verify Google account token.")
        } catch (e: GetCredentialException) {
            Log.e("Auth", "Credential Manager error", e)
            SignInOutcome.Error(e.localizedMessage ?: "Google Sign-In failed. Please try again.")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("Auth", "Firebase sign-in failed", e)
            SignInOutcome.Error(e.localizedMessage ?: "Authentication failed.")
        }
    }

    suspend fun attemptAutoSignIn(context: Context) {
        if (Firebase.auth.currentUser != null) return
        val activity = context.findActivity() ?: return
        val credentialManager = CredentialManager.create(activity)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(context.getString(R.string.default_web_client_id))
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                Firebase.auth.signInWithCredential(firebaseCred).await()
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Auto sign-in cancelled", e)
        } catch (e: NoCredentialException) {
            Log.i("Auth", "No previously authorized Google account for silent sign-in")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("Auth", "Silent auto sign-in skipped: ${e.message}")
        }
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Credential state clear warning: ${e.message}")
            }
            Firebase.auth.signOut()
        }
    }
}
