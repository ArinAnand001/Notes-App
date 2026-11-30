package com.anand.notes

import android.os.Bundle
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.anand.notes.auth.GoogleAuthManager
import com.anand.notes.drive.DriveBackupClient
import com.anand.notes.security.PinLockManager
import com.anand.notes.ui.NotesScreen
import com.anand.notes.ui.NotesViewModel
import com.anand.notes.ui.PinLockScreen
import com.anand.notes.ui.VaultWelcomeScreen
import com.anand.notes.ui.WelcomeLoadingScreen
import com.anand.notes.update.AppUpdateManager
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val viewModel: NotesViewModel by viewModels()
    private var isLocked by mutableStateOf(false)
    private var authReady by mutableStateOf(false)
    private var showWelcome by mutableStateOf(false)
    private var isPickingMedia = false
    private var darkTheme by mutableStateOf(true)
    private var driveAuthorizationIsAutomatic = false
    private var driveAuthorizationInProgress = false
    private var driveBackupRunning = false
    private var driveSyncQueued = false
    private var updateDownloadId: Long? = null
    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (completedId != updateDownloadId) return
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val query = DownloadManager.Query().setFilterById(completedId)
            manager.query(query).use { cursor ->
                if (cursor != null && cursor.moveToFirst()) {
                    val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    if (status == DownloadManager.STATUS_SUCCESSFUL) installDownloadedUpdate()
                    else showMessage("Update download failed. Please try again.")
                }
            }
        }
    }

    private val driveAuthorizationLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            driveAuthorizationInProgress = false
            if (result.resultCode != RESULT_OK || result.data == null) {
                if (driveAuthorizationIsAutomatic) {
                    getSharedPreferences("my_notes_sync", MODE_PRIVATE).edit()
                        .putString("declined_drive_email", viewModel.googleUser.value?.email).apply()
                }
                showMessage("Google Drive permission was not granted. You can retry from Sync & Backup.")
                return@registerForActivityResult
            }
            try {
                val authorization = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(result.data!!)
                val accessToken = authorization.accessToken
                if (accessToken.isNullOrBlank()) {
                    showMessage("Google Drive did not return an access token.")
                } else {
                    getSharedPreferences("my_notes_sync", MODE_PRIVATE).edit()
                        .remove("declined_drive_email").apply()
                    runBackup(accessToken, showResult = !driveAuthorizationIsAutomatic)
                }
            } catch (error: Exception) {
                showMessage("Could not finish Drive authorization: " +
                    (error.localizedMessage ?: "unknown error"))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            this, updateReceiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isLocked = PinLockManager.hasPin(this)
        darkTheme = PinLockManager.isDarkTheme(this)
        showWelcome = !GoogleAuthManager.currentUser(this).let { it != null } &&
            !getSharedPreferences("my_notes_onboarding", MODE_PRIVATE).getBoolean("guest_mode", false)
        applyScreenshotSetting()

        lifecycleScope.launch {
            val restoredUser = GoogleAuthManager.restoreSession(this@MainActivity)
            if (restoredUser != null) {
                viewModel.setGoogleUser(restoredUser)
                showWelcome = false
            } else {
                viewModel.clearGoogleUser()
                showWelcome = !getSharedPreferences("my_notes_onboarding", MODE_PRIVATE)
                    .getBoolean("guest_mode", false)
            }
            authReady = true
            if (restoredUser != null && !isLocked) requestDriveAccess(automatic = true)
        }

        setContent {
            if (isLocked) {
                PinLockScreen(
                    accountEmail = viewModel.googleUser.value?.email,
                    darkTheme = darkTheme,
                    onUnlock = { enteredPin ->
                        val verified = PinLockManager.verify(this@MainActivity, enteredPin)
                        if (verified) {
                            isLocked = false
                            if (viewModel.googleUser.value != null) requestDriveAccess(automatic = true)
                        }
                        verified
                    }
                )
            } else if (!authReady) {
                WelcomeLoadingScreen(darkTheme = darkTheme)
            } else if (showWelcome) {
                VaultWelcomeScreen(
                    darkTheme = darkTheme,
                    onGoogleSignIn = ::signInWithGoogle,
                    onContinueAsGuest = {
                        getSharedPreferences("my_notes_onboarding", MODE_PRIVATE)
                            .edit().putBoolean("guest_mode", true).apply()
                        showWelcome = false
                    }
                )
            } else {
                NotesScreen(
                    viewModel = viewModel,
                    darkTheme = darkTheme,
                    onDarkThemeChange = { enabled ->
                        PinLockManager.setDarkTheme(this, enabled)
                        darkTheme = enabled
                    },
                    onGoogleSignIn = ::signInWithGoogle,
                    onGoogleSignOut = ::signOutGoogle,
                    onDriveBackup = { requestDriveAccess() },
                    onAutoDriveSync = { requestDriveAccess(automatic = true) },
                    pinEnabled = PinLockManager.hasPin(this),
                    onPinSet = { pin ->
                        PinLockManager.setPin(this, pin)
                        isLocked = false
                    },
                    onPinClear = {
                        PinLockManager.clearPin(this)
                        isLocked = false
                    },
                    onVerifyPin = { pin -> PinLockManager.verify(this, pin) },
                    autoLock = PinLockManager.isAutoLockEnabled(this),
                    onAutoLockChange = { enabled ->
                        PinLockManager.setAutoLockEnabled(this, enabled)
                    },
                    blockScreenshots = PinLockManager.blocksScreenshots(this),
                    onBlockScreenshotsChange = { enabled ->
                        PinLockManager.setBlockScreenshots(this, enabled)
                        applyScreenshotSetting()
                    },
                    onPickingMediaChange = { isPickingMedia = it },
                    onCheckUpdates = ::checkForAppUpdates
                )
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(updateReceiver) }
        super.onDestroy()
    }

    private fun checkForAppUpdates() {
        lifecycleScope.launch {
            showMessage("Checking for updates…")
            try {
                val update = AppUpdateManager.checkForUpdate(BuildConfig.VERSION_CODE)
                if (update == null) {
                    showMessage("My Notes is up to date · " + BuildConfig.VERSION_NAME)
                } else {
                    showMessage("Version ${update.versionName} found. Downloading update…")
                    updateDownloadId = AppUpdateManager.download(this@MainActivity, update.apkUrl)
                }
            } catch (error: Exception) {
                showMessage(error.localizedMessage ?: "Could not check for updates.")
            }
        }
    }

    private fun installDownloadedUpdate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls()
        ) {
            showMessage("Allow My Notes to install updates, then tap App Update again.")
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                    .setData(Uri.parse("package:$packageName"))
            )
            return
        }
        try {
            val apk = java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS),
                "my-notes-update.apk")
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
            val installIntent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(installIntent)
        } catch (error: Exception) {
            showMessage(error.localizedMessage ?: "Could not open the Android installer.")
        }
    }

    override fun onResume() {
        super.onResume()
        applyScreenshotSetting()
    }

    override fun onStop() {
        if (!isChangingConfigurations && !isPickingMedia &&
            PinLockManager.hasPin(this) && PinLockManager.isAutoLockEnabled(this)
        ) {
            isLocked = true
        }
        super.onStop()
    }

    private fun applyScreenshotSetting() {
        if (PinLockManager.blocksScreenshots(this)) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun signInWithGoogle() {
        lifecycleScope.launch {
            try {
                val user = GoogleAuthManager.signIn(this@MainActivity)
                viewModel.setGoogleUser(user)
                getSharedPreferences("my_notes_onboarding", MODE_PRIVATE)
                    .edit().putBoolean("guest_mode", false).apply()
                showWelcome = false
                showMessage("Signed in as " + user.email)
                requestDriveAccess(automatic = true)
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
                getSharedPreferences("my_notes_onboarding", MODE_PRIVATE)
                    .edit().putBoolean("guest_mode", true).apply()
                showMessage("Signed out. Your notes remain on this device.")
            } catch (error: Exception) {
                showMessage(error.localizedMessage ?: "Could not sign out.")
            }
        }
    }

    private fun requestDriveAccess(automatic: Boolean = false) {
        val user = GoogleAuthManager.currentUser(this)
        if (user == null) {
            if (!automatic) showMessage("Sign in with Google before syncing your notes.")
            return
        }
        val syncPrefs = getSharedPreferences("my_notes_sync", MODE_PRIVATE)
        if (automatic && syncPrefs.getString("declined_drive_email", null) == user.email) return
        val previouslySyncedAccount = syncPrefs.getString("drive_account_email", null)
        if (automatic && !previouslySyncedAccount.isNullOrBlank() &&
            !previouslySyncedAccount.equals(user.email, ignoreCase = true)
        ) {
            showMessage("This device was previously synced with " + previouslySyncedAccount +
                ". Open Sync & Backup to connect this Google account.")
            return
        }
        if (driveAuthorizationInProgress) return
        if (driveBackupRunning) {
            if (automatic) driveSyncQueued = true
            return
        }
        if (!automatic) syncPrefs.edit().remove("declined_drive_email").apply()

        driveAuthorizationIsAutomatic = automatic
        driveAuthorizationInProgress = true
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DriveBackupClient.APP_DATA_SCOPE)))
            .build()

        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent == null) {
                        driveAuthorizationInProgress = false
                        showMessage("Google Drive permission was required, but no consent screen was returned.")
                    } else {
                        driveAuthorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    }
                } else {
                    driveAuthorizationInProgress = false
                    val token = authorization.accessToken
                    if (token.isNullOrBlank()) {
                        showMessage("Google Drive did not return an access token.")
                    } else {
                        syncPrefs.edit().remove("declined_drive_email").apply()
                        runBackup(token, showResult = !automatic)
                    }
                }
            }
            .addOnFailureListener { error ->
                driveAuthorizationInProgress = false
                if (!automatic) {
                    showMessage("Google Drive authorization failed: " +
                        (error.localizedMessage ?: "unknown error"))
                }
            }
    }

    private fun runBackup(accessToken: String, showResult: Boolean = true) {
        if (driveBackupRunning) return
        driveBackupRunning = true
        lifecycleScope.launch {
            if (showResult) showMessage("Syncing notes and photos with Google Drive…")
            try {
                val localNotes = viewModel.snapshotForBackup()
                val result = withContext(Dispatchers.IO) {
                    DriveBackupClient.backupAndMerge(applicationContext, localNotes, accessToken)
                }
                viewModel.applySyncedNotes(result.notes)
                GoogleAuthManager.currentUser(this@MainActivity)?.email?.let { email ->
                    getSharedPreferences("my_notes_sync", MODE_PRIVATE).edit()
                        .putString("drive_account_email", email).apply()
                }
                if (showResult) {
                    val count = result.notes.count { !it.isDeleted }
                    val photoCount = result.notes.sumOf { note ->
                        runCatching { org.json.JSONArray(note.imageUris).length() }.getOrDefault(0)
                    }
                    showMessage(
                        (if (result.createdNewBackup) "First Drive photo backup created. "
                        else "Drive backup and photo merge complete. ") +
                            count + " notes and " + photoCount + " photo attachments saved."
                    )
                }
            } catch (error: Exception) {
                showMessage(error.localizedMessage ?: "Google Drive backup failed.")
            } finally {
                driveBackupRunning = false
                if (driveSyncQueued) {
                    driveSyncQueued = false
                    requestDriveAccess(automatic = true)
                }
            }
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
