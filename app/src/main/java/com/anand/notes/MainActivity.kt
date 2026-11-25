package com.anand.notes

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.anand.notes.auth.GoogleAuthManager
import com.anand.notes.drive.DriveBackupClient
import com.anand.notes.ui.NotesScreen
import com.anand.notes.ui.NotesViewModel
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val viewModel: NotesViewModel by viewModels()

    private val driveAuthorizationLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode != RESULT_OK || result.data == null) {
                showMessage("Google Drive permission was not granted.")
                return@registerForActivityResult
            }
            try {
                val authorization = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(result.data!!)
                val accessToken = authorization.accessToken
                if (accessToken.isNullOrBlank()) showMessage("Google Drive did not return an access token.")
                else runBackup(accessToken)
            } catch (error: Exception) {
                showMessage("Could not finish Drive authorization: " + (error.localizedMessage ?: "unknown error"))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val restoredUser = GoogleAuthManager.restoreSession(this@MainActivity)
            if (restoredUser != null) viewModel.setGoogleUser(restoredUser)
            else viewModel.clearGoogleUser()
        }

        setContent {
            NotesScreen(
                viewModel = viewModel,
                onGoogleSignIn = ::signInWithGoogle,
                onGoogleSignOut = ::signOutGoogle,
                onDriveBackup = ::requestDriveAccess
            )
        }
    }

    private fun signInWithGoogle() {
        lifecycleScope.launch {
            try {
                val user = GoogleAuthManager.signIn(this@MainActivity)
                viewModel.setGoogleUser(user)
                showMessage("Signed in as " + user.email)
            } catch (error: Exception) {
                showMessage(error.localizedMessage ?: "Google sign-in failed.")
            }
        }
    }

    private fun signOutGoogle() {
        lifecycleScope.launch {
            try {
                GoogleAuthManager.signOut(this@MainActivity)
                viewModel.clearGoogleUser()
                showMessage("Signed out. Your notes remain on this device.")
            } catch (error: Exception) {
                showMessage(error.localizedMessage ?: "Could not sign out.")
            }
        }
    }

    private fun requestDriveAccess() {
        if (GoogleAuthManager.currentUser(this) == null) {
            showMessage("Sign in with Google before backing up.")
            return
        }
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DriveBackupClient.APP_DATA_SCOPE)))
            .build()

        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent == null) {
                        showMessage("Google Drive permission was required, but no consent screen was returned.")
                    } else {
                        driveAuthorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    }
                } else {
                    val token = authorization.accessToken
                    if (token.isNullOrBlank()) showMessage("Google Drive did not return an access token.")
                    else runBackup(token)
                }
            }
            .addOnFailureListener { error ->
                showMessage("Google Drive authorization failed: " + (error.localizedMessage ?: "unknown error"))
            }
    }

    private fun runBackup(accessToken: String) {
        lifecycleScope.launch {
            showMessage("Syncing notes with Google Drive…")
            try {
                val localNotes = viewModel.snapshotForBackup()
                val result = withContext(Dispatchers.IO) {
                    DriveBackupClient.backupAndMerge(localNotes, accessToken)
                }
                viewModel.applySyncedNotes(result.notes)
                val count = result.notes.count { !it.isDeleted }
                showMessage(
                    if (result.createdNewBackup) "First Drive backup created. " + count + " notes saved."
                    else "Drive backup merged. " + count + " notes available."
                )
            } catch (error: Exception) {
                showMessage(error.localizedMessage ?: "Google Drive backup failed.")
            }
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
