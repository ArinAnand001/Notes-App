# Development roadmap

## Phase 0 — Repository reset
- [x] Preserve the previous implementation on a backup branch.
- [x] Remove the old Supabase implementation from the main branch.
- [x] Document the new Google Drive direction.
- [ ] Add the fresh Android/Gradle project.

## Phase 1 — Local notes
- [ ] Create and build the Kotlin Android project.
- [ ] Add Room database and migrations.
- [ ] Implement create, read, update and delete.
- [ ] Add autosave and local search.
- [ ] Verify all note operations work in airplane mode.

## Phase 2 — Google account and Drive
- [ ] Configure Google identity sign-in.
- [ ] Request Drive app-data authorization separately.
- [ ] Verify appDataFolder file creation, update, list and delete.
- [ ] Store tokens securely and implement revocation/sign-out behaviour.

## Phase 3 — Synchronisation
- [ ] Define a versioned backup format.
- [ ] Implement upload/download and retry handling.
- [ ] Add tombstones and conflict preservation.
- [ ] Test on two Android devices using the same Google account.
- [ ] Test account switching, offline edits and interrupted uploads.

## Phase 4 — Release
- [ ] Add automated debug/release builds.
- [ ] Configure protected signing secrets.
- [ ] Test upgrade installation and data retention.
- [ ] Produce and verify the APK.
