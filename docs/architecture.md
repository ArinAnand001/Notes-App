# My Notes — architecture and data flow

## Components

- Android UI: Jetpack Compose.
- Local persistence: Room/SQLite, database file `arins_notes.db` in the app-private sandbox.
- Identity: Credential Manager obtains a Google ID token; the app exchanges it with Supabase Auth.
- Session protection: AES-GCM encrypted Supabase session blob; encryption key in Android Keystore.
- Drive authorization: Google Identity Services AuthorizationClient; after Google sign-in the app requests the separate `drive.appdata` scope, and the same authorization path is available from Sync & Backup.
- Backup: Drive API v3 application-specific `appDataFolder`; versioned ZIP containing note JSON and photo bytes.
- App updates: Supabase Storage public `app-updates` bucket containing the APK and `version.json`.
- Build: Gradle, JUnit unit tests and GitHub Actions signed release APK workflow.

## Data ownership and storage

Room is the source of truth for on-device notes. Note contents are not sent to Supabase. Supabase Auth handles Google identity/session issuance; Supabase Storage hosts update binaries only. After Google sign-in, the app requests separate Drive app-data permission and runs an initial merge when permission is available. Later note saves and restored authenticated sessions trigger event-driven sync.

Photo selections are stored as URI references with persisted read permission. When a backup is created, the app reads those photo bytes and puts them inside the ZIP. When restored, photo files are extracted into app-private storage and note records reference those local files.

## Authentication versus Drive authorisation

Google sign-in and Google Drive permission are separate operations. The Google ID token is sent to Supabase Auth to establish the app identity. That sign-in alone does not grant Drive access. When the user initiates backup, Google Identity Services requests `https://www.googleapis.com/auth/drive.appdata` and returns a short-lived access token for the backup request. The app does not persist the Drive access token or a Drive refresh token.

## Backup merge policy

- Records are merged by note ID and `updatedAt` (last-write-wins for ordinary edits).
- Archived state, Trash timestamp and permanent-deletion state are stored in the backup manifest.
- After seven days in Trash, note contents and photos are removed and a content-free deletion marker is retained so a stale Drive snapshot or another device cannot resurrect the note.
- Permanent deletion markers take precedence over live copies.
- Photo bytes are bundled in the ZIP. Older JSON-only backups are still read; local photos are preserved where possible during that migration.

## Known limitations

1. Sync is event-driven after sign-in/session restore and note saves while the app is active; there is no continuous or scheduled background sync.
2. Last-write-wins is not a full conflict-resolution protocol for simultaneous edits to the same note on multiple devices.
3. Local notes are not partitioned into separate profiles by Google account. The app blocks automatic upload when the signed-in email changes from the last synced email, but existing local notes remain visible on the device. Use a device-level profile or clear app data before handing the device to another person.
4. Custom category-name preferences are local to the device; the category strings attached to individual notes are included in backup.
5. Room data and Drive ZIP backups are not application-level encrypted. The PIN is a local app lock, not encryption at rest.

## Security boundaries

- No Google OAuth client secret, Supabase secret key, Drive access token or app signing key belongs in the APK or Git repository.
- The Supabase publishable key embedded in the app is a client-side public key; write-capable Supabase secrets remain in GitHub Actions/Supabase configuration.
- Keep the GitHub repository private while maintaining the app's signing and release pipeline.
