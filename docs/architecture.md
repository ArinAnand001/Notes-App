# Arin's Notes — architecture

## Current baseline

- Android UI: Jetpack Compose.
- Local persistence: Room / SQLite.
- Google identity: Credential Manager.
- Google API authorization: Google Identity Services AuthorizationClient.
- Cloud storage: Drive API v3 appDataFolder using the narrow \`drive.appdata\` scope.
- Network: HTTPS requests to Drive API.
- Build: Gradle + GitHub Actions.

## Authentication and authorization are separate

Credential Manager signs the user in and returns identity information. Drive permission is requested separately, only when the user initiates a backup. A Google ID token itself does not grant Drive access.

The Drive OAuth access token is short-lived and used only for the current backup operation. The app does not persist access or refresh tokens.

## Local notes

Room is the local source of truth. Notes are stored on the device before a backup is attempted. A deleted note is represented as a tombstone (\`isDeleted\`) so a later backup can propagate the deletion to another device.

## Backup file

The first implementation stores a JSON snapshot named \`arins_notes_backup.json\` in Drive's \`appDataFolder\`. This space is hidden from the regular Drive file browser and is only accessible to this app.

The snapshot includes a schema version and note IDs, text, timestamps and deletion state. On a manual backup, the app downloads the previous snapshot, merges records by note ID and latest edit timestamp, then uploads the result.

## Known limitations before production sync

1. Backup is manually triggered; background scheduling is not implemented.
2. Last-write-wins by timestamp is a simple merge policy. A concurrent edit race can still overwrite one device's snapshot. Add per-note versions, a durable change log and conflict copies before relying on simultaneous multi-device editing.
3. Add retry/backoff, resumable upload, checksum validation and recovery for interrupted requests.
4. Add backup format migrations and tests for malformed/older snapshots.
5. Define account-switch and sign-out handling for pending offline changes.

## Security

- No backend client secret is embedded in the APK.
- Drive access is limited to \`drive.appdata\`.
- The app requests the Drive scope only when the user selects backup.
- Keep signing keys and OAuth secrets out of Git.
