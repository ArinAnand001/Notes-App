# Initial architecture

Status: **proposed baseline**. Validate the Google authorization flow and Drive storage behaviour before implementing cloud sync.

## 1. Local-first application

The Room database is the source of truth while the app is running. Creating, editing, moving, pinning or deleting a note must work offline and persist locally without waiting for Drive.

A note should have a stable ID generated on the device, content, metadata, created/updated timestamps and sync state. Deletion should use a tombstone until the deletion has been synchronised to other devices.

## 2. Google identity and Drive access

Google sign-in identifies the account. Drive access is a separate authorization step; do not assume that an ID token automatically grants Drive API access.

For private app-owned sync data, evaluate the Drive `appDataFolder` space and the narrow `drive.appdata` scope. This is hidden application data, not a normal folder users browse in My Drive. Explain that distinction in the app before asking for permission.

Do not request broad Drive access unless a product feature genuinely requires users to browse or select ordinary Drive files.

## 3. Sync engine

The sync engine should:

- Track local changes and pending uploads.
- Retry transient network failures with backoff.
- Store the last successful sync cursor/state.
- Apply remote changes idempotently.
- Retain tombstones until other devices can observe deletions.
- Detect concurrent edits and preserve both versions rather than silently losing content.
- Expose sync state and actionable errors to the user.

The exact Drive file format, indexing strategy and conflict-resolution protocol must be decided and tested before the sync implementation is considered complete.

## 4. Background work

Use WorkManager for deferrable backup/sync jobs. Also sync when the app returns to the foreground and when connectivity becomes available. Do not promise an exact background sync interval; Android controls job scheduling.

## 5. Security

- Keep tokens in secure platform-backed storage.
- Never embed a web OAuth client secret in the Android APK.
- Request only the minimum Google scopes.
- Keep signing keys and credentials out of Git.
- Provide sign-out and account-switch behaviour, and define what happens to local notes when an account is removed.

## 6. Initial implementation order

1. Native Android shell and build.
2. Room entities, DAO, database and repository.
3. Notes list and editor with local autosave.
4. Google sign-in and Drive authorization.
5. Drive file operations in isolation.
6. Sync metadata, conflict handling and background retries.
7. Multi-device testing before adding advanced features.
