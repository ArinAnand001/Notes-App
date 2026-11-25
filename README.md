# Arin's Notes

A native Android notes app with **offline-first local storage** and **Google Drive app-data backup**. Supabase and Firebase are not used.

## Included in this first build

- Kotlin + Jetpack Compose Android app.
- Room database for notes stored locally on the device.
- Create, edit, search and move notes to trash.
- Google account sign-in using Android Credential Manager.
- Separate Google Drive authorization using Google Identity Services.
- Manual backup and merge to the app's private Drive \`appDataFolder\`.
- GitHub Actions workflow that builds a debug APK.

## Important Drive behaviour

The app uses Google's \`drive.appdata\` scope. The backup is stored in a hidden app-specific Drive area; it does **not** appear in the normal Drive file list. The area is accessible only to this app.

The first backup creates \`arins_notes_backup.json\`. Later backups download the stored snapshot, merge records by note ID and last-edit timestamp, then upload the merged snapshot. This is an initial manual backup/merge implementation, not yet a continuously running or conflict-proof sync engine. Simultaneous edits on multiple devices need more testing and a stronger conflict protocol before being relied on.

## Open in Android Studio

1. Clone this repository and open its root folder.
2. Let Android Studio sync Gradle.
3. Run \`./gradlew signingReport\` to get the debug signing SHA-1.
4. In Google Cloud Console, create an **Android OAuth client** for package \`com.anand.notes\` using that debug SHA-1.
5. Create or use a **Web application OAuth client ID** in the same Google Cloud project.
6. Enable the **Google Drive API** for that Cloud project.
7. Replace \`YOUR_WEB_CLIENT_ID.apps.googleusercontent.com\` in \`app/src/main/res/values/strings.xml\` with the Web client ID. This is a client ID, not a client secret.
8. Install the app on a device with Google Play services.

No OAuth client secret, access token or refresh token belongs in this Android repository. Keep the Web client ID as a non-secret configuration value.

## Google Drive permission

The app asks for Drive access only when the user taps **Back up and merge**. It requests:

\`https://www.googleapis.com/auth/drive.appdata\`

The app does not request broad access to the user's normal Drive files.

## Build an APK

The GitHub Actions workflow runs on pushes to \`main\` and can also be started manually from the Actions tab. After a successful run, download the **ArinsNotes-debug-apk** artifact from that workflow run.

For a local build:

\`\`\`bash
./gradlew assembleDebug
\`\`\`

APK output:

\`app/build/outputs/apk/debug/app-debug.apk\`

## Project structure

\`\`\`
app/src/main/
  java/com/anand/notes/
    auth/       Google account identity
    data/       Room database and notes repository
    drive/      Google Drive app-data backup client
    ui/         Compose screen and ViewModel
    MainActivity.kt
  res/          app name, theme and OAuth client ID placeholder
docs/
  architecture.md
  roadmap.md
.github/workflows/
  android.yml
\`\`\`

## Privacy and repository safety

- Keep this repository private while developing.
- Never commit OAuth client secrets, access tokens, refresh tokens, keystores or passwords.
- Local note content stays in the Room database unless the user explicitly starts a Drive backup.
- Signing and production release configuration will be added separately from the debug APK workflow.


> Build validation: see the latest run under GitHub Actions.


The CI job installs Android SDK Platform 36 and Build Tools 36.0.0 before building.

The CI setup installs platform-tools and the Android 36 platform explicitly.
