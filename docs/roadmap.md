# Development roadmap

## Phase 0 — Repository reset
- [x] Preserve the previous Supabase implementation on a backup branch.
- [x] Remove Supabase from the main branch.
- [x] Document Google Drive app-data storage.

## Phase 1 — Working Android foundation
- [x] Add Kotlin + Jetpack Compose project.
- [x] Add Room local database.
- [x] Implement create, edit, search and soft delete for notes.
- [x] Add GitHub Actions debug APK workflow.
- [ ] Verify the first Actions build and install on a physical Android device.

## Phase 2 — Google account and Drive
- [x] Add Google account sign-in using Credential Manager.
- [x] Request Drive app-data authorization separately.
- [x] Implement initial Drive backup and merge.
- [ ] Configure Google Cloud OAuth clients and enable Drive API.
- [ ] Test first backup, restore/merge and access revocation.

## Phase 3 — Reliable synchronisation
- [ ] Add per-note versions and a conflict-copy strategy.
- [ ] Add background scheduling and network retry/backoff.
- [ ] Add resumable uploads and integrity checks.
- [ ] Test offline edits and concurrent edits on two Android devices.

## Phase 4 — Notes product features
- [ ] Rich text editor and formatting.
- [ ] Folders, labels, pinning and archive.
- [ ] Attachments and images.
- [ ] Reminders and notifications.
- [ ] Export, import and encrypted local backup.

## Phase 5 — Release
- [ ] Configure protected release signing.
- [ ] Test updates and data retention.
- [ ] Produce a signed release APK.
