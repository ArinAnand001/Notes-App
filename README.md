# My Notes

A native Android notes app built with Kotlin, Jetpack Compose and Room. The app is offline-first: note content is stored locally on the device, then synced to the signed-in user's Google Drive after separate Drive access is granted.

## Features

- Create, edit, search and categorize notes, with Home and Work shortcuts.
- Monthly calendar for reviewing notes by last-updated date.
- Add up to 10 photo attachments to a note.
- Pin and star important notes.
- Archive notes and restore them.
- Move notes to Trash; Trash entries are retained for seven days, then converted to permanent deletion markers.
- Google sign-in, optional four-digit app lock, auto-lock, screenshot blocking and light/dark appearance.
- Google Drive backup/merge after Drive access is granted; automatic sync after sign-in and note saves while the app is active, including attached photo bytes.
- In-app update check backed by a public Supabase Storage manifest and APK.

## Theme: Midnight Plum

The app uses the Midnight Plum design theme: deep purple and near-black in dark mode, a soft lilac in light mode.
It is ported from the theme's CSS (`midnight-plum.css`), keeping the same token names.

- `ui/theme/MidnightPlum.kt` holds the dark and light palettes, the eight note colours, the type scale, the corner radii
  and `MidnightPlumTheme(darkTheme) { ... }`, which also colours the status and navigation bars.
- Inside the theme, read tokens with `MaterialTheme.plum.accent`, `.ink2`, `.surface`, and so on, or use the standard
  Material colour roles, which are mapped to the same palette.
- `res/drawable/ic_plum_logo.xml` is the theme's logo, used on the welcome and PIN lock screens.
- `res/values/themes.xml` starts the splash window and system bars on the dark page colour so there is no flash.
- Note cards take their colour from the note's category (Home, Work, General, Personal, Ideas, Important).

To change a colour, edit it once in `PlumDark` or `PlumLight`.

## Where data is stored

| Data | Storage location |
|---|---|
| Note titles, text, categories, flags and timestamps | Room/SQLite database in this app's private storage on the Android device |
| Selected photo attachments | The app stores the selected photo URI and a persisted read permission; the original photo remains with its Android/media provider until backed up |
| Photos restored from Drive backup | App-private `files/drive_backup_photos` directory |
| Google sign-in session | Encrypted locally with AES-GCM; its encryption key is held by Android Keystore |
| PIN verifier and app preferences | Android SharedPreferences; the PIN verifier is HMAC-protected with an Android Keystore key |
| User-controlled backup | The signed-in user's hidden Google Drive `appDataFolder`, after Google Drive access is granted through Sync & Backup |
| Sign-in identity/session issuance | Supabase Auth, using Google as the identity provider |
| App update APK and `version.json` | Public Supabase Storage bucket `app-updates` |
| Source code and CI artifacts | Private GitHub repository and GitHub Actions artifact storage |

**Supabase does not store note text or photo content.** In this app it is used for Google-backed authentication and distributing app updates. There is no Firebase integration and no Supabase database table containing notes.

## Backup and synchronisation behaviour

- Notes remain local until Google Drive access has been granted. After a successful Google sign-in, the app requests the separate Drive app-data permission and runs an initial merge. If permission is declined, the user can retry from **Settings → Sync & Backup**.
- Once permission is granted, the app syncs after note saves and when an authenticated session is restored at app startup. This is event-driven sync while the app is active, not continuous background sync.
- Drive backup uses the narrow `https://www.googleapis.com/auth/drive.appdata` scope. Its application data folder is hidden from the normal Drive file list and is accessible to this app.
- The app uses a last-write-wins merge for edits. Concurrent edits to the same note on different devices are not a conflict-proof collaboration system.
- A permanent deletion is represented in the backup by a content-free ID marker, so an older backup cannot bring the note back. The note's title, body and photo references are removed from the local record when it is permanently deleted.
- Each Google account has its own Drive app-data area. Use the same Google account on each device when you intend to share one backup. The app stores the last synced email and blocks automatic upload if a different Google account is later used on the same device. Local notes are still device-local and are not partitioned into separate on-device profiles.
- Custom category names are stored locally. A note's category value is backed up, but the custom category list itself is not separately synced.

## Google Cloud and Supabase configuration

The app uses Google OAuth for native Android sign-in and a separate Google Drive authorization request:

1. Enable the Google Drive API in the Google Cloud project.
2. Register an Android OAuth client for package `com.anand.notes` and the SHA-1 certificate used to sign the installed APK.
3. Register a Web application OAuth client. Its client ID is the value packaged in `strings.xml`.
4. Configure the Google provider in Supabase Auth with the corresponding Google client ID(s) and client secret. The secret belongs in Supabase configuration and must never be packaged in the APK or committed to Git.
5. Configure the OAuth consent screen as External for a public consumer app. While the app is in Testing status, only explicitly listed test users can sign in. Once the OAuth app is published and any required verification is complete, users do not need to be individually added as test users.
6. Declare the `drive.appdata` scope in the OAuth consent configuration. Google currently classifies this as a non-sensitive Drive scope.

Do not add users' email addresses to the Android OAuth client itself. The test-user allowlist applies only while an External OAuth app is in Testing status.

## Build and release

GitHub Actions runs unit tests, creates a signed release APK and publishes the APK plus `version.json` to Supabase Storage. The workflow requires the repository secrets:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`
- `SUPABASE_SECRET_KEY`

Do not commit the keystore, passwords or Supabase secret key. The Android package ID is `com.anand.notes`.

For a local development build:

```bash
./gradlew testDebugUnitTest assembleDebug
```

A local release build requires the same signing environment variables as CI:

```bash
./gradlew assembleRelease
```

## Security notes and known boundaries

- The four-digit PIN is an app access gate, not database encryption. The Room SQLite database and photo files are in Android app-private storage but are not encrypted by an application-level database cipher.
- Google Drive backup is stored in the user's Google account but is not additionally end-to-end encrypted by this app.
- The app does not perform background or real-time multi-device synchronisation.
- Test the signed release APK on target Android versions and devices before wider distribution.
