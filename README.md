# Arin's Notes

A fresh Android notes application built around **offline-first local storage** and **Google Drive sync**.

> This repository is the clean starting point for the new implementation. The previous Supabase-based implementation is preserved on the backup branch and is not part of `main`.

## Planned foundation

- **Platform:** Native Android application
- **Language and UI:** Kotlin + Jetpack Compose
- **Local storage:** Room database
- **Cloud sync:** Google Drive app data storage, using the signed-in Google account
- **Background work:** WorkManager
- **Authentication and authorization:** Google identity sign-in, followed by explicit Drive authorization
- **Builds:** Gradle and GitHub Actions

There will be no Supabase or Firebase dependency.

## Product principles

1. Notes must remain usable without an internet connection.
2. Every edit is saved locally before cloud synchronisation is attempted.
3. Cloud sync must be recoverable and must not silently overwrite conflicting edits.
4. Google authentication and Google Drive permissions are separate concerns and will be handled explicitly.
5. Credentials, signing keys and local configuration must never be committed to this repository.

## Development sequence

1. Establish the Android project and confirm a reproducible debug build.
2. Add local Room storage and basic note create/edit/delete flows.
3. Add Google account sign-in and request the minimum Drive permission needed.
4. Implement Drive backup and multi-device sync, including retry and conflict handling.
5. Add search, folders, reminders, attachments and other features incrementally.
6. Configure a protected release build and APK distribution.

See [the architecture notes](docs/architecture.md) for the initial design constraints.

## Repository safety

- Keep this repository private during development.
- Never commit OAuth client secrets, access tokens, refresh tokens, keystores or passwords.
- Android client identifiers are not secrets, but should still be added only when required.
- Use GitHub Actions secrets for signing material.
