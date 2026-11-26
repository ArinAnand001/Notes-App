# My Notes — release checklist

## Implemented in the current app

- [x] Kotlin + Jetpack Compose Android application.
- [x] Room local database with migrations.
- [x] Google sign-in through Credential Manager and Supabase Auth.
- [x] Google Drive app-data authorization after Google sign-in.
- [x] Event-driven ZIP backup/merge after note saves and restored sign-in sessions, including attached photo bytes.
- [x] Note creation, editing, search, categories, pin and star.
- [x] Monthly calendar and paper-style note editor with formatting, checklist, voice, drawing, photos, emoji, bullets and numbering.
- [x] Archive, restore, delete confirmation and seven-day Trash.
- [x] Permanent deletion markers to prevent backup resurrection.
- [x] PIN lock, auto-lock, screenshot blocking and themes.
- [x] In-app APK update check and Supabase Storage publishing.
- [x] Unit tests for note backup merge policy.
- [x] Signed release APK build in GitHub Actions.

## Still recommended before public distribution

- [ ] Test upgrades from each previously distributed signed APK on physical devices.
- [ ] Test Drive backup/restore with two separate Google accounts and two Android devices.
- [ ] Add a formal privacy policy and support contact to the OAuth consent screen and any store listing.
- [ ] Consider application-level encryption for the Room database and Drive backup.
- [ ] Consider per-account local note partitioning for shared devices.
- [ ] Replace last-write-wins with conflict copies/versioning if simultaneous multi-device edits become a supported use case.
- [ ] Decide whether to distribute directly as a signed APK or prepare a Google Play App Bundle and Play App Signing configuration.
