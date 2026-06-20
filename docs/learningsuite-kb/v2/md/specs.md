# Foldio Product Specs (v2)

What the shipped Foldio product does, from the user's perspective. Functional behavior only — no acceptance criteria, no implementation details. For the server wire contract see the **API Reference** document. For section descriptions see the **Index**.

## Contents

- F01 — Authentication, Sessions & App Lock
- F02 — Files & Folders
- F03 — Upload & Download
- F04 — Opening & Editing Files
- F05 — File Versioning
- F06 — Multi-Device Sync
- F07 — Conflict Resolution
- F08 — Offline Access
- F09 — Storage, Quota Recovery & Settings
- F10 — Zero-Knowledge Encryption
- F11 — Home, Navigation & Notifications


<div class="pagebreak"></div>

# F01 — Authentication, Sessions & App Lock

**Purpose.** Ensure only the owner can access their files, using a zero-knowledge identity model where the server never learns the password. Sessions persist across app restarts but expire on inactivity, and the app can be locked behind biometrics. *(API: see A01.)*

## Registration & email verification
- Users register with an email and password. Email format is validated and password strength is enforced.
- Registration creates a **pending** account and triggers a verification email. **Login is rejected until the email is verified.** A pending-verification screen lets the user resend the email; the verification result surfaces back on the login screen.
- Verification links are single-use and time-limited; requesting a new email invalidates the prior link. Unverified accounts are purged automatically after a window.
- **Zero-knowledge:** the plaintext password is never sent to or stored by the server. The client derives an authentication key locally using server-dictated parameters; the server stores only a hash of that key plus the user's *wrapped* (encrypted) master key. The master key is generated on the client and is never recoverable by the server.

## No account recovery
- There is **no password reset / "forgot password"** flow. A forgotten password permanently and irrecoverably destroys access to the account and all encrypted data. The app warns the user of this at registration and requires explicit acknowledgement.

## Login & sessions
- After verification the user logs in once and stays logged in across app restarts.
- Login returns a short-lived **access token** and a long-lived **refresh token**, plus the wrapped master key so the client can unwrap it locally. New access tokens are obtained silently via the refresh token.
- The session auto-expires after an inactivity period, returning the user to login.
- **Refresh-token rotation:** each refresh consumes the old token and issues a new one; reusing a consumed token is treated as theft and invalidates all of the user's sessions.

## App lock (biometric / password re-lock)
- The app can re-lock itself (on cold start when enrolled, and after an **auto-lock timeout**) and require the user to unlock before reaching their files.
- Two unlock paths: **password** (re-derives the wrapping key and unwraps the cached master key, works offline) and **biometric** (a system biometric prompt unwraps a key protected by the device's secure hardware).
- Biometric unlock and the auto-lock timeout are toggled in Settings. An option to "sign in to a different account" wipes the locally cached keys.

## Password change
- Changing the password is a **two-phase, email-confirmed** flow: the user requests the change in-app (verifying the current password), receives a confirmation email, and the change takes effect only after following the confirmation deep link (which requires no active session).
- The master key is *re-wrapped* under the new password, never regenerated — existing files stay accessible. A successful change logs the user out of **all** devices.

## Security & isolation
- Each user's data is fully isolated; every request is scoped to the authenticated user.
- Failed logins return a single generic error that does not reveal whether the email exists or the password was wrong; no session is created on failure. Auth endpoints are rate-limited with backoff.
- First-launch onboarding is shown once per fresh install (tracked on the device, not the server).


<div class="pagebreak"></div>

# F02 — Files & Folders

**Purpose.** The core surface for organizing, finding, and acting on files and folders. *(API: see A02.)*

## Content model
- Every entry is an item with a type of **FOLDER** or **REGULAR** (a regular file). Folders contain other items; regular files reference stored (encrypted) bytes.
- Names must be unique within the same parent folder; duplicates are rejected.

## Create, rename, move, delete
- Create folders at the root or nested inside other folders.
- Rename any owned file or folder (contents preserved on a folder rename).
- Move a file or folder elsewhere via an in-screen move picker; moving a folder moves all of its contents. Moving a folder into its own descendant is rejected (circular move). Items can also be moved by **drag-and-drop**.
- **Copy / paste:** an item can be copied and pasted elsewhere to duplicate it within the account.
- Delete files and folders, including non-empty folders (recursive, permanent). Deleting a folder that contains an item with an active upload is refused with a warning.

## Batch operations
- Multi-select files and folders and apply **batch delete** or **batch move**, with retry of just the failed items if some fail.
- Synchronous batch operations are atomic and capped at 100 items; large batches and folder copies run **asynchronously**, reporting progress/results over the sync stream (see F06 / A06).

## Browsing, sorting & filtering
- Toggle between **list and grid** views at any time (a client-side preference).
- **Folders always sort before files** — never overridable. Within that grouping, sort by **name**, **date**, **size**, or **type** (groups files by kind: Image → Video → Audio → Document → Archive → Other, then alphabetically); direction can be flipped.
- **Filter by file kind** (Image, Video, Audio, Document, Archive, Other) to show only regular files of that kind.
- Listings are paginated with an opaque cursor.

## Search, recents & breadcrumb
- **Search** items by name across the whole account, optionally scoped to a folder's subtree, with scope chips and a list of recent searches. Empty searches show an empty state, not an error.
- **Recents** surfaces the most recently *modified* items (reading a file does not bump it).
- A server-authoritative **breadcrumb** trail of ancestor folders lets the UI show and navigate the current path.

## Downloading & opening
- A file can be **downloaded to the device's Downloads folder** and **opened in an external app** for viewing or editing (see F04). The download goes straight to Downloads — the user is not asked to pick a destination.

## Other
- The file list and Home surface available account storage / usage (see F09).
- Tablet layouts can show a two-pane / navigation-rail browser.
- Every successful change notifies the user's other devices in real time (see F06).


<div class="pagebreak"></div>

# F03 — Upload & Download

**Purpose.** Get files into and out of the cloud reliably, treating interruptions as normal and never restarting from zero. *(API: see A03.)*

## Upload sources (shipped)
- Upload via the **device document picker**, single-file or multi-file (a multi-select batch is capped at 50 files per pick). All file types are selectable, so images and documents alike are reachable through the picker.
- There is **no in-app camera capture** and **no dedicated gallery/photo-library picker** in v1 — both were specified but not implemented. Images are uploaded through the standard document picker like any other file.

> **MVP / shipped-state note.** In-app **Camera** capture was specified but **not implemented**. Treat camera-capture references in older specs as out of scope.

## Chunked, resumable upload
- Files are uploaded in ordered chunks; the maximum file size is **1 GB**.
- Uploads **resume from the last confirmed chunk** automatically after connectivity loss, app kill, or device restart — they never restart from the beginning.
- After exhausting automatic retries, the upload is marked failed and the user can manually retry (which resumes, not restarts).
- If an upload session expires, the app transparently starts a new session and shows a "restarting" state rather than an error.
- The uploaded file appears in the correct folder immediately on completion — no manual refresh.

## Progress & cancellation
- Active uploads (and downloads) show progress, including an OS **progress notification** visible while the app is closed (completion is shown, then cleared). See F11 for notification details.
- An in-progress upload or download can be cancelled at any time. A cancelled partial upload does not appear in the file list and surfaces no error.

## Connectivity & storage conditions
- The **Wi-Fi-only** preference is respected mid-transfer: on mobile data the transfer pauses with a "waiting for Wi-Fi" indicator and resumes when Wi-Fi returns.
- If device storage fills mid-upload, the upload pauses with a storage-full warning and the session is preserved for manual resume after space is freed.

## Download
- Files can be downloaded to the local cache for offline access (see F08), and downloaded to the device's Downloads folder for use outside the app (see F04).
- Downloads use a time-limited signed URL and support ranged fetches, so a client can retrieve and verify individual chunks.

## Encryption note
- All content is encrypted **on the client before upload** and decrypted **on the client after download**; the server stores and returns opaque ciphertext only (see F10).


<div class="pagebreak"></div>

# F04 — Opening & Editing Files

**Purpose.** Let users view and edit their files using the apps already installed on the device. **Foldio has no in-app file viewer/renderer** — there is no built-in image, PDF, video, or audio preview. Files are decrypted locally and handed to an external app. *(API: see A03.)*

> **MVP / shipped-state note.** In-app **Preview** was specified but **not implemented** — it was deliberately pivoted to the OS ("open in external app"). Treat any "in-app preview" reference in older specs as out of scope.

## View, edit, and export
- **Open / view:** the app decrypts the file to a temporary location and opens it in a compatible external app (a system "view" action). If no compatible app is installed, the user gets a clear message — never a silent failure.
- **Edit with save-back:** a file can be opened for editing in an external app. When the user finishes and the file was modified, Foldio reads the changed bytes back, re-encrypts them, and uploads them as a **new version** of the file (using the file's current version as the edit base, so a concurrent change is caught as a conflict — see F07).
- **Download out:** a file can be downloaded to the device's **Downloads folder** for use outside the app (separate from the offline cache). The file goes straight to Downloads — the user is not asked to pick a destination.
- Large files prompt a download-confirmation gate before opening/editing, so the user controls when big transfers happen.

## Platform support
- **Android:** view, edit-with-save-back, and download-to-Downloads are all available.
- **iOS:** external view/edit is **out of scope in v1** (a no-op); offline download still functions.

## Offline behavior
- A file that has already been downloaded/cached can be opened offline.
- A file that is not cached shows a clear "unavailable offline" state rather than an error (see F08).

## Encryption note
- Files are only ever decrypted into a temporary, controlled location at the moment of opening; plaintext is not persisted in the regular cache (see F10).


<div class="pagebreak"></div>

# F05 — File Versioning

**Purpose.** Give users a recovery path from accidental overwrites via a complete version history. *(API: see A04.)*

## How versions are created
- Uploading a file whose name matches an existing file in the same folder creates a **new version**; the previous version stays fully intact. No prior version is ever silently overwritten.

## Browsing & restoring
- View the full version history per file, newest first, showing each version's upload timestamp, file size, originating device name, pin state, and which version is current.
- Preview any past version before deciding to restore it.
- **Restore** any past version: this creates a *new* version entry at the top and advances the "current" pointer. Intermediate versions remain intact (restore is non-destructive). Other devices are notified of the change.

## Pinning & deletion
- **Pin** a version to protect it from removal; unpin to allow removal again.
- **Delete** any owned version that is *not current and not pinned* — this is the only way a version is permanently removed.
- The current version cannot be deleted directly (it must first be superseded by a new upload or a restore). Deleting a pinned version requires unpinning first. Both are blocked with a clear message.
- **Bulk cleanup** deletes all non-current, non-pinned versions of a file in one action (behind a confirmation), and reports how many were removed. Pinned and current versions are untouched.

## Retention guarantees
- Version history is **never auto-deleted** by the system — no pruning, eviction, or sync ever removes versions on the server.
- Deleting a file cascades to remove all of its versions and their stored bytes (no orphans).
- Local cache eviction reclaims cached bytes only; version *records* are retained and can be re-downloaded on demand.

## Storage note
- All versions count toward the account storage quota (see F09). An upload that would exceed the quota is rejected when the upload session is initiated.
- Each version carries its own encryption key (see F10); restoring or copying a version reuses the original encrypted bytes, so no re-encryption is needed and the restored content is bit-identical.


<div class="pagebreak"></div>

# F06 — Multi-Device Sync

**Purpose.** Keep every logged-in device current automatically and invisibly, with transparent sync state. *(API: see A05.)*

## Real-time propagation
- Changes made on one device — upload, rename, move, delete, version restore, version delete — propagate automatically to all of the user's other logged-in devices, in the background, with no user action.
- Propagation is delivered over a persistent real-time event stream. Each change produces an event delivered to **all** of the user's active connections (including the device that made the change).
- Each event carries enough information for a device to update its local state without an extra fetch.

## Sync state visibility
- Sync state is always communicated to the user: initializing, in progress (with visible progress), paused, resumed, completed, failed, and conflict-detected.
- A network drop moves sync to a **paused** state and informs the user; reconnection auto-resumes and the resumed state is shown.
- With **Wi-Fi-only** enabled on mobile data, sync does not proceed and shows "waiting for Wi-Fi"; it resumes on Wi-Fi.
- A sync failure after retries shows a failed state with a clear error and a manual retry option.

## Reconnection & catch-up
- On reconnect, a device resumes from where it left off: it replays the events it missed if they are still within the retention window, or is told to perform a full resync if it has fallen too far behind.
- The most recent event is always available, so a device that is already up to date reconnects with no replay and no full resync.
- A device can query how many events have occurred since a given checkpoint to gauge how far behind it is.

## Progress for long-running work
- Uploads emit per-chunk progress events.
- Asynchronous batch operations (large moves/deletes, folder copy) report progress and a single terminal completed/failed result over the stream, rather than blocking an HTTP response.

## Session revoke
- Logging out (or confirming a password change) on any device emits a **session-revoke** event that logs the other affected devices out.


<div class="pagebreak"></div>

# F07 — Conflict Resolution

**Purpose.** When two devices edit the same file concurrently, never silently discard a version; let the user choose. *(API: see A07.)*

## Detection
- Foldio uses optimistic concurrency: an edit declares the version it is based on. If the file has moved on since then, a **conflict** is detected before any overwrite occurs.
- Detection happens as early as possible — when an upload is initiated — so a doomed upload is caught before bytes are sent; a residual race at completion is also caught.
- Conflicts are surfaced to the user from the sync feed and a conflict-resolution screen. The conflict identifies both sides (the user's version and the other device's version) so the UI can show details. No version is silently discarded; at least one fully recoverable copy always survives.
- A related "deleted elsewhere" race — editing a file another device has deleted — is detected and surfaced the same way.

## The resolution choices (resolved on the client)
- **Keep mine:** re-submit the upload with an explicit **overwrite** intent. The user's version becomes current; the other device's version is preserved as history. The UI warns first, since this intentionally supersedes the other edit.
- **Keep theirs / discard:** drop the local edit. No server call is needed; the other device's version stays current.
- **Save as new (keep both):** re-upload the local copy as a **new, independent file** under a different name. Both files remain stored, accessible, and downloadable.

## After resolution
- Once resolved, no conflict indicator remains and the file returns to normal. Other devices reconcile automatically from the normal update event when the current version changes.

Resolution is entirely a client decision built on the normal upload flow plus an `overwrite` flag — there are no dedicated server "resolve" endpoints.


<div class="pagebreak"></div>

# F08 — Offline Access

**Purpose.** Keep previously downloaded content readable and shareable while offline, and clearly gate actions that need connectivity.

## Available-offline vs one-time download
- A file can be marked **"available offline"** (pinned): it is downloaded and automatically kept up to date in the background so the latest version is always cached.
- A file can also be downloaded **once** for immediate use without pinning it.
- A dedicated **Offline Files** screen lists what is available offline and lets the user add or remove items.

## What works offline
- Files that were previously downloaded/cached remain fully accessible offline — they can be opened in external apps and exported (see F04).
- The folder structure and file listing remain available offline, served from the local (encrypted) cache.

## What is blocked offline
- All **write operations** — upload, rename, move, delete, sort changes, drag — require connectivity. There is **no offline write queue** in v1; writes do not proceed offline.
- Write actions are made *unavailable* (disabled) while offline, not merely warned-after-tap, with a clear explanation.
- A clear **offline indicator** is shown whenever there is no connectivity.

## Reconnect behavior
- On reconnect, write actions and sync re-enable automatically, the offline indicator dismisses, and no app restart is needed.

## Encryption note
- Cached files are stored **encrypted at rest** on the device; an uncached file shows an "unavailable offline" state rather than failing (see F04, F10).


<div class="pagebreak"></div>

# F09 — Storage, Quota Recovery & Settings

**Purpose.** Give users visibility into and control over their cloud and on-device storage, plus a control panel for account, security, sync, and cache. *(API: see A06, A01.)*

## Cloud storage usage
- Foldio shows the account's cloud storage usage against its quota, on both Home and Settings.
- Usage is broken down by **file kind** — Image, Video, Audio, Document, Archive, Other — derived from each current file's MIME type (folders count as zero), shown as a segmented bar and a breakdown card.
- A separate figure reports the bytes consumed by **version history** (older, non-current versions).
- In-flight uploads reserve quota while running; the app distinguishes used, reserved, and available space.

## Quota recovery
- When an upload is rejected because the account is over quota, a **quota-recovery** flow helps the user reclaim space by reviewing in-flight upload sessions and cancelling some or all of them (which frees their reserved bytes), then retrying.

## On-device storage management
- The app shows an on-device breakdown (cloud usage, downloaded files, cache, available device storage) and a device-storage card.
- Users can **clear the local cache** (behind confirmation) without affecting cloud data, and manage which files are kept offline (see F08).

## Settings
- **Account:** view current account info (email and created date). *Account info is view-only in v1 — there is no in-app email-change.*
- **Password:** change the master password via the two-phase, email-confirmed flow (see F01).
- **Security:** toggle biometric unlock and set the auto-lock timeout (see F01).
- **Sync:** toggle **Wi-Fi-only sync** (enabling it pauses sync on mobile data with "waiting for Wi-Fi"; resumes on Wi-Fi). A manual refresh is available via pull-to-refresh and a "retry connection" action rather than a Settings "sync now" button.
- **Appearance:** choose the theme mode (light / dark / system).
- **Cache & offline:** clear local cache; open the Offline Files manager.
- **Log out:** the server-side session is invalidated and reopening the app does not restore the session.

> **MVP / shipped-state note.** In-app **email editing** and a Settings **"sync now"** button appear in older specs but are **not** in the shipped build.


<div class="pagebreak"></div>

# F10 — Zero-Knowledge Encryption

**Purpose.** Foldio is zero-knowledge: the server can never read a user's content, password, or keys. This chunk describes the actual encryption model used by the app; it is a product capability, not an implementation mandate.

## Identity & keys
- **Password never leaves the device.** From the password the client derives keys with **Argon2id** (the server publishes the exact parameters — 64 MiB memory, 3 iterations, parallelism 1, 32-byte output, 16-byte salt — and the client must match them, or auth is rejected). The same password is derived twice under different salts to produce two independent values: the **auth key** sent to the server, and a **wrapping key** that never leaves the device.
- **Master key.** Each user has a 32-byte **master key**, generated on the client at registration. It encrypts all of the user's content. It exists only in memory during a session and is never written to disk in plaintext.
- **Wrapped master key.** The master key is wrapped with **AES-256-GCM** under the password-derived wrapping key (a 60-byte blob: 12-byte IV + 32-byte ciphertext + 16-byte tag) and only ever leaves the device in this wrapped form. The server stores the wrapped blob but can never unwrap it.
- **No recovery.** Because the server holds no recoverable key material, a forgotten password is unrecoverable (see F01). A password change re-wraps the *same* master key under the new password — existing files stay readable.

## Content encryption (per-version DEK envelope)
- **Per-version data key.** Every uploaded file *version* gets its own freshly generated 32-byte **data-encryption key (DEK)**. The DEK encrypts that version's chunks; the DEK itself is wrapped under the master key and sent/stored as an opaque `wrappedDek` blob. The server stores it verbatim and never interprets it.
- **Chunk encryption.** Each chunk is sealed with **AES-256-GCM** under the version's DEK. A fresh random 12-byte nonce is generated per chunk and travels with it (the wire chunk is `nonce ‖ ciphertext ‖ tag`). The chunk's authenticated data binds only the chunk's **position** (its index, the total chunk count, and whether it is the last chunk) — not the file or version identity.
- **Why the server can byte-copy.** Neither the DEK wrap nor the chunk authentication binds the file/version id. That is deliberate: it lets the server reuse a version's exact ciphertext + `wrappedDek` for **restore** and **copy** with no re-encryption, and the client still decrypts cleanly.
- **Integrity.** The client verifies a SHA-256 over the assembled ciphertext at upload, and verifies authentication tags at decryption. A wrong master key, a tampered wrap, or a swapped key/ciphertext fails loudly as an integrity error rather than producing garbage. The server runs **no** content processing (no thumbnails, transcoding, OCR, indexing, virus scan, or cross-user de-duplication), and plaintext content and file names never appear in server logs or errors.

## On-device protection
- **App lock keys.** For "remember me" and biometric unlock, a copy of the wrapped master key is protected by the device's secure hardware (Android Keystore / iOS Keychain). Two modes: a silent device-credential unlock that restores the session on cold start, and a biometric-gated unlock that requires a face/fingerprint prompt (see F01). Only one is enrolled at a time.
- **At-rest data.** Locally cached file content is encrypted at rest. Auth/session data at rest and the local database use separate device-hardware-backed encryption. Session tokens are split by sensitivity: the short-lived access token in memory, the long-lived refresh token encrypted on disk.
- **Backups.** Locally stored keys and app data are excluded from the device's automatic cloud backups.
- **Failure handling.** If decryption fails (e.g. secure storage is unavailable), the app shows a clear error and offers re-download rather than displaying corrupt content.



<div class="pagebreak"></div>

# F11 — Home, Navigation & Notifications

**Purpose.** The app's primary shell: a Home dashboard, top-level navigation, and OS progress notifications. These surfaces are shipped but were under-described in the original specs.

## Home dashboard
- Home is the app's start screen. It aggregates: the storage usage card/breakdown (see F09), a **Recents** strip, an **offline files** strip, and an active-operations indicator for in-flight transfers.
- Items on Home support inline actions — open/edit, download, mark available offline, rename, move, copy, delete, and view versions — without first navigating into the file browser.

## Navigation
- The app uses a five-destination top-level navigation: **Home, Files, Recents, Sync, Settings**.
- On phones this is a bottom navigation bar; on tablets it becomes a navigation rail, and the file browser can show a two-pane layout.
- Sub-screens reached from these tabs include the file browser (per folder), search, file versions, conflict resolution, offline files, and the device-info screen.

## Progress notifications
- Uploads and downloads continue in the background and show **OS progress notifications** (filename + percentage) while the app is closed; completion is shown then cleared.
- A one-time **notifications rationale** screen appears after login to explain why the notification permission is requested; the OS permission is then requested on supported platforms.
- Notifications are used for **upload/download progress**, not for sync events.

## Platform note
- Progress notifications and the external open/edit flow are most complete on **Android**; some background/notification behavior differs on **iOS** (see F03, F04).
