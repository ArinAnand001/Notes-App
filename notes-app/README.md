# Arin's Notes: private cloud notes for Android

A native Android notes app with real Google sign-in (or a guest mode), a rich text editor with inline photos, and offline-first sync to each user's own private cloud space.

- **Package:** `com.anand.notes`
- **Android:** 8.0 (API 26) and newer
- **Cloud:** Supabase (Postgres + Storage), free plan
- **Build:** GitHub Actions produces a signed release APK, using the same key every time

---

## What's inside

| Area | What you get |
|---|---|
| **Sign-in** | The native "Sign in with Google" sheet (Android Credential Manager, Google Identity Services) with an account picker. The ID token is exchanged for a Supabase session, which is stored encrypted with a key in the Android Keystore and refreshed automatically. The app has sign out, switch account and delete account. Cancelled sign-ins, missing accounts, network errors and OAuth configuration errors each get a clear message (the configuration error shows the exact package name and SHA-1 to register). **Continue as guest** works without an account; see Guest mode below. |
| **Notes** | Create, edit, autosave (half a second after you stop typing), pin, archive, colour, labels, folders, reminders, Trash with restore (emptied automatically after 30 days), delete forever, make a copy, and note info (created and edited dates, word count). |
| **Editor** | Bold, italic, underline and strikethrough. Title, Heading and Subheading styles. Bulleted, numbered and checklist lists (tap the box to tick). Left, centre and right alignment, text colours, links (add, edit, open, remove), and undo/redo. Pasted content is cleaned. |
| **Media** | Multiple photos per note, placed between paragraphs. Each photo can be resized (S, M, L, Full, or drag the handle), moved up or down, captioned, removed and viewed full screen (pinch to zoom, swipe between photos). Documents and other files can be attached and opened in any app. Photos are resized to 2048 px and compressed before upload. |
| **Sync** | Offline first: every change is saved on the phone straight away and uploaded when there's a connection. Phones pull changes from your other devices every 45 s while open and whenever the app is reopened. Images upload in the background even after the app is closed. IDs are made on the phone, so syncing never creates duplicates. If the same note's text is edited on two phones at once, both versions are kept. Settings changed on one phone (pin, colour and so on) merge with text edited on another. |
| **Privacy** | Every user only ever sees their own rows and files, enforced by the database (row-level security), not just by the app. Data isn't stored in anyone's personal Google Drive. Optional app lock with a **4-digit PIN** or fingerprint, face or screen lock, plus an option to hide content in recent apps. |
| **More** | Grid or list layout, search with highlighted matches and filters, reminders (notification opens the note), export as PDF, share (text plus attachments), backup and restore (.zip), storage management, light/dark/system themes, text size and an update check. |

### Screens

Splash · Google sign-in · All notes · Create/Edit note · Pinned · Reminders · Folders · Labels · Archive · Trash · Search · Settings & account · Full-screen image viewer · Lock screen

### Guest mode

**Continue as guest** on the sign-in screen opens the app with no account. Guest notes, images and files are saved on that phone only: they never go to the cloud, aren't backed up, and are deleted if the app is uninstalled. Guest mode works even before the cloud is set up.

- **Settings › Sign in with Google** (as a guest) offers to **move the guest notes into the account**. They then upload and appear on every phone signed in to that account. Choose *Keep separate* to leave them on the phone instead.
- **Leave** returns to the sign-in screen. The guest notes stay, and *Continue as guest* brings them back.
- **Delete guest notes** erases them from the phone (you have to type DELETE).

### App lock

**Settings › Privacy & security › App lock** asks how to unlock:

- **4-digit PIN**: a PIN just for this app. You enter it twice to set it. You can add **Also unlock with fingerprint**, and **Change PIN** asks for the current PIN first.
- **Fingerprint or screen lock**: your phone's own fingerprint, face, pattern or PIN.

**Lock after leaving the app** can be set to immediately, 1, 5 or 30 minutes. Turning the lock off, or changing how you unlock, asks for the current PIN or fingerprint first.

The PIN is never stored, only a salted PBKDF2 hash of it, and it's checked on the phone. After 5 wrong tries the keypad waits 30 seconds, and each further wrong try doubles the wait, up to 30 minutes. **Forgot PIN?** lets you confirm it's you with the phone's screen lock or by choosing your Google account again, then set a new PIN. A guest on a phone with no screen lock can only reset, which deletes the guest notes.

---

## One-time setup (about 20 minutes)

You need: a GitHub account, a Supabase account (free), and a Google Cloud account (free).

### 1. GitHub: first build (gives you the SHA-1)

1. Create a repository, e.g. `notes-app`. Private is safest. If you want people to install updates from a public download link, make it public.
2. Upload **`Notes-app.zip`** (don't unzip it) with **Add file › Upload files**.
3. Create the file **`.github/workflows/build-apk.yml`** with **Add file › Create new file**, and paste the contents of `build-apk.yml`.
4. **Settings › Secrets and variables › Actions › Secrets › New repository secret**:
   - `KEYSTORE_PASSWORD`: a long password of your choice. **Keep a copy.** Every future update must be signed with the same key. This is required for public repositories and recommended for private ones.
5. Open **Actions › Notes app**. The build starts by itself; if it doesn't, click **Run workflow**.
6. When it finishes, the run's **Summary** shows:
   - **Package name:** `com.anand.notes`
   - **SHA-1 certificate fingerprint:** `AB:CD:…` (copy this)

   The first build also saves the signing key to `signing/release.keystore` in your repository. Don't delete it.

### 2. Supabase: the cloud database

1. Go to [supabase.com](https://supabase.com) and create a **New project**, e.g. "notes". The free plan allows two projects.
2. Open **SQL Editor › New query**, paste all of [`supabase/setup.sql`](supabase/setup.sql) and click **Run**. This creates the tables, the security rules, the sync functions and the private `note-media` storage bucket. Running it again later is safe.
3. Go to **Project Settings › API Keys** and copy:
   - the **Project URL** (`https://xxxx.supabase.co`)
   - the **Publishable key** (`sb_publishable_…`). The legacy *anon* key also works.

   Both are safe to put in the app. They only work together with a signed-in user, and the database's row-level security decides what that user can see. Never use the *secret*/*service_role* key in the app.

### 3. Google Cloud: Sign in with Google

1. Go to [console.cloud.google.com](https://console.cloud.google.com) and create a project, e.g. "Notes".
2. **Google Auth Platform › Get started**: enter the app name and your email, choose **External** and finish.
3. **Data access**: the default `openid`, `…/auth/userinfo.email` and `…/auth/userinfo.profile` scopes are all the app uses. Don't add others.
4. **Clients › Create client › Web application**, named "Notes (Supabase)". Copy its **Client ID** and **Client secret**.
5. **Clients › Create client › Android**:
   - Package name: `com.anand.notes`
   - SHA-1: the fingerprint from step 1.6

   If you also build in Android Studio, create a second Android client with your debug SHA-1 (see below).
6. **Audience › Publish app**. These basic scopes don't need Google's review. If you skip this step, only test users you add can sign in.

Then back in **Supabase › Authentication › Sign In / Providers › Google**:
- Turn it **on**.
- **Client IDs:** paste the **Web** client ID. If there are several, put the Web one first, separated by commas.
- **Client Secret:** paste the Web client secret.
- Leave **Skip nonce checks** off. The app sends a nonce.
- Click **Save**.

### 4. GitHub: connect the app to the cloud

In **Settings › Secrets and variables › Actions › Variables › New repository variable**, add:

| Variable | Value |
|---|---|
| `SUPABASE_URL` | `https://xxxx.supabase.co` |
| `SUPABASE_PUBLISHABLE_KEY` | `sb_publishable_…` |
| `GOOGLE_WEB_CLIENT_ID` | the **Web** client ID, `…apps.googleusercontent.com` |

Then run the build again: **Actions › Notes app › Run workflow**.

### 5. Install

Open `https://github.com/<you>/<repo>/releases/latest/download/Arin-s-Notes.apk` on the phone, or download the APK from the latest run's **Artifacts** if the repository is private. Tap it and allow installs from this source if Android asks.

---

## Updating the app

Upload a new `Notes-app.zip` (or push changes to the `notes-app/` folder). Each build is signed with the same saved key and has a higher version number, so it installs over the old one and keeps everything. In the app, **Settings › About › Check for updates** looks at the latest GitHub release. This works for public repositories.

To rename the app, change `APP_NAME` at the top of `build-apk.yml` and build again.

## Building in Android Studio

Open the `notes-app` folder. Create `notes-app/local.properties` (it's never committed) with:

```properties
SUPABASE_URL=https://xxxx.supabase.co
SUPABASE_PUBLISHABLE_KEY=sb_publishable_xxxx
GOOGLE_WEB_CLIENT_ID=xxxx.apps.googleusercontent.com
```

Debug builds are signed with your computer's debug key, which has a different SHA-1. Find it with `./gradlew signingReport` and register it as another Android client in Google Cloud. The app also shows its own SHA-1 under **Settings › About › App signing details**.

---

## How it works

```
 Android app (com.anand.notes)                      Supabase (your project)
 ┌───────────────────────────────┐                  ┌─────────────────────────────────┐
 │ Screens & editor (assets/www) │                  │ Auth: Google ID token → session │
 │ Offline copy (IndexedDB)      │ HTTPS, with the  │ Postgres: notes, labels         │
 │ Sync engine                   │ user's own token │   + row-level security          │
 │ Native Java: Google sign-in,  │  ──────────────▶ │   + push_notes() merging        │
 │ Keystore, uploads, reminders, │                  │ Storage: note-media/<user id>/  │
 │ app lock, PDF, sharing        │                  │                                 │
 └───────────────────────────────┘                  └─────────────────────────────────┘
```

- **Native shell + web UI.** This follows the same pattern as Arin's Vault. The screens and rich text editor are HTML/CSS/JS served from the app's own assets at `https://appassets.androidplatform.net`. They never come from the internet. Everything device-related is native Java: sign-in, Keystore encryption, pickers, image compression, uploads, alarms, biometrics, printing and sharing. The page can only reach Android through a fixed list of bridge methods.
- **Sync protocol.** Each note has `rev` (any change), `crev` (text change) and `mrev` (settings change). A phone uploads changed notes with the revisions it last saw, and `push_notes` saves them in a single database transaction:
  - New notes are inserted.
  - If someone else changed the text meanwhile, the server answers **conflict**, and the phone keeps both versions (one becomes "… (conflicted copy)").
  - Settings merge independently of the text; if both phones changed settings, the newest change wins.
  - Permanent deletes leave an empty marker, so other phones remove the note too.

  Phones download rows changed since their last sync, re-reading a 2-minute overlap so no late commit is ever missed.
- **Images** are stored at `note-media/<user id>/<image id>`. Notes refer to them by ID, so an image stays exactly where it was placed on every device. Upload and delete jobs are queued on the phone and retried until they succeed.

## Permissions

| Permission | Why |
|---|---|
| Internet, network state | Sync, and knowing when you're back online |
| Notifications | Reminders (asked the first time you set one) |
| Schedule exact alarms | Optional: on-time reminders. Without it, reminders can be a few minutes late |
| Run at startup | Put reminders back after the phone restarts |
| Biometric | Optional app lock |

There are no storage, camera, contacts or location permissions. Photos and files are chosen with Android's system pickers. From Google, the app only gets your name, email and profile photo.

## Free plan limits (Supabase)

500 MB database and 1 GB of files per project, with files up to 50 MB each. Photos are compressed to roughly 200–500 KB.

**Free projects pause after a week with no activity.** Any use of the app counts as activity. If it does pause, the app shows "The Supabase project is paused". Restore it from the Supabase dashboard; nothing is lost, and notes keep working offline meanwhile. The Pro plan never pauses.

## Troubleshooting

| You see | Fix |
|---|---|
| "This build isn't connected to a cloud project yet" | Add the three repository variables (step 4) and build again. |
| "Google sign-in isn't set up for this app yet" | In Google Cloud, create the **Android** client with the package and SHA-1 shown in the message, in the same project as the Web client. Changes can take a few minutes to apply. |
| "The cloud refused the sign-in" (*Unacceptable audience*, *provider not enabled*) | In Supabase, turn on the Google provider and put the **Web** client ID first under Client IDs. |
| "The cloud database isn't set up yet" | Run `supabase/setup.sql` in the SQL Editor. |
| "The Supabase project is paused" | Restore the project in the Supabase dashboard. |
| The build fails at "Prepare the signing key" | Add `KEYSTORE_PASSWORD`, or put back the original password. |
| Forgot the app PIN | Tap **Forgot PIN?** on the lock screen and confirm with the phone's screen lock or your Google account. |
| The update won't install ("App not installed") | It was signed with a different key. Keep `signing/release.keystore` and the same password. |

## Project layout

```
notes-app/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── java/com/anand/notes/
│   │   ├── MainActivity.java   WebView host, pickers, sharing, lock timing, network
│   │   ├── Bridge.java         the methods the UI can call
│   │   ├── Auth.java           Google sign-in (Credential Manager) → Supabase session
│   │   ├── SecureStore.java    Keystore-encrypted session storage
│   │   ├── Media.java          photo/file import, compression, local files
│   │   ├── MediaSync.java      upload/download/delete queue, storage clean-up
│   │   ├── MediaWorker.java    background uploads (WorkManager)
│   │   ├── Reminders.java, ReminderReceiver.java, BootReceiver.java
│   │   ├── Lock.java           app-lock settings, biometric / screen-lock prompt
│   │   ├── Pin.java            4-digit PIN (salted hash, tries and waits)
│   │   ├── Printer.java        PDF export via Android printing
│   │   ├── Backup.java         .zip backup and restore
│   │   └── Http.java, Config.java, Events.java
│   ├── assets/www/             index.html, app.css, app.js (screens), editor.js,
│   │                           sync.js (offline store + sync), db.js, sanitize.js, native.js
│   └── res/                    theme, icons, splash, file-provider paths
├── supabase/setup.sql          database, security rules, sync functions, storage
├── build.gradle, settings.gradle, gradle.properties, gradlew (+ wrapper)
└── README.md
```

The workflow file (`build-apk.yml`) goes in your repository at `.github/workflows/build-apk.yml`.
