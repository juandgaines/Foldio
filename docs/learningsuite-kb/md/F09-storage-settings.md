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
