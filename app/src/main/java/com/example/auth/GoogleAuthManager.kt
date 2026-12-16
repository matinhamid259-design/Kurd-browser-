package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class GoogleProfileInfo(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?
)

fun FirebaseUser.toProfileInfo(): GoogleProfileInfo = GoogleProfileInfo(
    uid = uid,
    displayName = displayName?.takeIf { it.isNotBlank() } ?: email ?: "Google User",
    email = email.orEmpty(),
    photoUrl = photoUrl?.toString()
)

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

object GoogleAuthManager {
    private const val TAG = "KurdGoogleAuth"
    private const val UNAVAILABLE_MESSAGE =
        "Google Sign-In is not available on this device. You can keep using KURD Browser in Guest mode."

    private fun firebaseAuthOrNull(): FirebaseAuth? = runCatching { Firebase.auth }
        .onFailure { Log.w(TAG, "FirebaseAuth unavailable: ${it.message}") }
        .getOrNull()

    private fun credentialManagerOrNull(context: Context): CredentialManager? =
        runCatching { CredentialManager.create(context) }
            .onFailure { Log.w(TAG, "CredentialManager unavailable: ${it.message}") }
            .getOrNull()

    private fun resolveDefaultWebClientId(context: Context): String? = runCatching {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId == 0) null else context.getString(resId).takeIf { it.isNotBlank() }
    }.getOrNull()

    fun observeAuthState(): Flow<GoogleProfileInfo?> = callbackFlow {
        val auth = firebaseAuthOrNull()
        if (auth == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toProfileInfo())
        }
        auth.addAuthStateListener(listener)
        awaitClose { runCatching { auth.removeAuthStateListener(listener) } }
    }

    fun attemptSilentSignIn(
        context: Context,
        scope: CoroutineScope,
        onComplete: (GoogleProfileInfo?) -> Unit = {}
    ) {
        val auth = firebaseAuthOrNull() ?: run {
            onComplete(null)
            return
        }
        val current = auth.currentUser
        if (current != null) {
            onComplete(current.toProfileInfo())
            return
        }
        val activity = context.findActivity() ?: run {
            onComplete(null)
            return
        }
        val clientId = resolveDefaultWebClientId(context) ?: run {
            onComplete(null)
            return
        }
        val credentialManager = credentialManagerOrNull(context) ?: run {
            onComplete(null)
            return
        }
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()

        scope.launch {
            try {
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    onComplete(auth.currentUser?.toProfileInfo())
                } else {
                    onComplete(null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                onComplete(null)
            }
        }
    }

    fun signInWithGoogle(
        context: Context,
        scope: CoroutineScope,
        onSuccess: (GoogleProfileInfo) -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit
    ) {
        val activity = context.findActivity() ?: run {
            onError("Unable to launch Google Sign-In without an Activity context.")
            return
        }
        val auth = firebaseAuthOrNull() ?: run {
            onError(UNAVAILABLE_MESSAGE)
            return
        }
        val clientId = resolveDefaultWebClientId(context) ?: run {
            onError(UNAVAILABLE_MESSAGE)
            return
        }
        val credentialManager = credentialManagerOrNull(context) ?: run {
            onError(UNAVAILABLE_MESSAGE)
            return
        }
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()

        scope.launch {
            try {
                val result = credentialManager.getCredential(activity, request)
                val cred = result.credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    val profile = auth.currentUser?.toProfileInfo()
                    if (profile != null) {
                        onSuccess(profile)
                    } else {
                        onError("Sign-in succeeded but profile is unavailable.")
                    }
                } else {
                    onError("Unexpected credential type received.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                onCancelled()
            } catch (e: GetCredentialProviderConfigurationException) {
                Log.w(TAG, "Google Sign-In provider unavailable: ${e.message}", e)
                onError(UNAVAILABLE_MESSAGE)
            } catch (e: GetCredentialUnsupportedException) {
                Log.w(TAG, "Google Sign-In unsupported: ${e.message}", e)
                onError(UNAVAILABLE_MESSAGE)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Google Sign-In failed", t)
                onError(t.localizedMessage ?: "Google Sign-In failed.")
            }
        }
    }

    fun signOut(context: Context, scope: CoroutineScope, onComplete: () -> Unit = {}) {
        val credentialManager = credentialManagerOrNull(context)
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager?.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    runCatching { firebaseAuthOrNull()?.signOut() }
                    onComplete()
                }
            }
        }
    }
}
