# Foldio: Zero-Knowledge Encrypted File Manager

Foldio is an offline-first, zero-knowledge file manager for Android and iOS, built with Kotlin Multiplatform and Compose Multiplatform during the PL Coding Mentoring Program.
It stores, organizes and syncs files across devices, and nobody but the user can read them. Not even the server.

<p align="center">
  <img src="docs/images/foldio-screens.png" alt="Foldio screens: global search, sync queue with conflicts and failed uploads, change passphrase" width="820" />
  <br><sub>Foldio app design from the PL Coding Mentoring Program.</sub>
</p>

## Zero-knowledge model

The server is never trusted.

- The password never leaves the device. It derives the encryption keys locally (Argon2id) and is never sent or stored.
- Files are encrypted on the device before upload (envelope encryption, AES-256-GCM). The server only stores ciphertext.
- Decryption happens only inside the app, unlocked by the password or biometrics.
- Keys at rest live in the Android Keystore and the iOS Keychain. The local database is encrypted with SQLCipher.

A compromised server exposes nothing readable. Details: [`docs/zero-knowledge-auth-guide-v5.md`](docs/zero-knowledge-auth-guide-v5.md).

## What the app does

- **Auth and sessions:** register, log in, zero-knowledge login, session persistence, biometric unlock.
- **Files and folders:** create folder trees, upload, rename, move, preview, search.
- **Uploads and downloads:** chunked, resumable uploads that survive process death, run by WorkManager on Android and BGTaskScheduler on iOS.
- **Multi-device sync:** server-sent events (SSE) keep devices current.
- **Conflict resolution:** optimistic concurrency control when the same file changes on two devices while offline.
- **Versioning:** keep several versions of a file and move between them.
- **Offline access:** pinned files and folders work without a connection.
- **External edit:** open a file in another app and save the change back as a new version.
- **Settings:** biometric unlock, storage management, passphrase change.

## Tech stack

| Area | Tools |
| --- | --- |
| Language and UI | Kotlin 2.3, Compose Multiplatform 1.10, Material 3 |
| Architecture | Clean Architecture, feature packages by layer (domain, data, presentation, database), MVVM with actions and one-time events |
| DI | Koin |
| Network | Ktor 3 client, kotlinx.serialization, SSE |
| Persistence | Room (KMP) with SQLCipher, DataStore, Paging 3 |
| Background work | WorkManager (Android), BGTaskScheduler (iOS) |
| Security | Argon2id key derivation, AES-256-GCM envelope encryption, Keystore and Keychain, AndroidX Biometric |
| Images and logging | Coil 3, Kermit |
| Tests | kotlin.test, Turbine, AssertK, Robolectric, Compose UI tests |

## Project structure

```
Foldio/
  composeApp/   shared KMP library: commonMain, androidMain, iosMain
  androidApp/   Android entry point
  iosApp/       iOS entry point (Xcode project)
  docs/         specs, backend API reference, architecture notes, decisions
```

Feature packages under `composeApp/src/commonMain/kotlin/com/plcoding/foldio/`: `auth`, `home`, `filemanagement`, `upload`, `downloads`, `sync`, `conflicts`, `versioning`, `externaledit`, `settings`, `notifications`, `quotarecovery`, plus shared `core` modules.

## Build and run

```bash
# Android
./gradlew :androidApp:installDebug

# Shared library checks
./gradlew :composeApp:compileAndroidMain :composeApp:compileTestKotlinIosSimulatorArm64
./gradlew :composeApp:allTests

# iOS: open iosApp/iosApp.xcodeproj in Xcode and run
```

The backend API is provided by the PL Coding Mentoring Program. See [`docs/backend-api/`](docs/backend-api/) for the endpoint reference.

## How it was built

Foldio was built AI-first with Claude Code and spec-driven development. Each feature starts from a spec in [`docs/spec-sections/`](docs/spec-sections/) with acceptance criteria, and the project's Claude Code skills encode the architecture rules. The process is written up in [`docs/ai-development-case-study.md`](docs/ai-development-case-study.md).

## Author

Juan David Gaines Puyo. [GitHub](https://github.com/juandgaines) · [LinkedIn](https://www.linkedin.com/in/juan-gaines/)

Built during the PL Coding Mentoring Program.
