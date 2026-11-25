package com.anand.notes.auth
import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.anand.notes.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

data class GoogleUser(val email: String, val displayName: String, val photoUrl: String?)

object GoogleAuthManager {
    private const val PREFS = "google_account"
    fun currentUser(context: Context): GoogleUser? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val email = prefs.getString("email", null) ?: return null
        return GoogleUser(email, prefs.getString("name", null).orEmpty(), prefs.getString("photo", null))
    }

    suspend fun signIn(activity: Activity): GoogleUser {
        val webClientId = activity.getString(R.string.default_web_client_id).trim()
        require(webClientId.isNotBlank() && !webClientId.startsWith("YOUR_") &&
            webClientId.endsWith(".apps.googleusercontent.com")) {
            "Google sign-in is not configured. Add your Web OAuth client ID to strings.xml first."
        }
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = CredentialManager.create(activity).getCredential(activity, request)
        val credential = result.credential
        require(credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Google returned an unsupported credential. Please try again."
        }
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        val user = GoogleUser(google.id, google.displayName ?: google.id, google.profilePictureUri?.toString())
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("email", user.email)
            .putString("name", user.displayName)
            .putString("photo", user.photoUrl)
            .apply()
        // ID tokens are deliberately not persisted. Drive authorization is a separate flow.
        return user
    }

    suspend fun signOut(activity: Activity) {
        CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
