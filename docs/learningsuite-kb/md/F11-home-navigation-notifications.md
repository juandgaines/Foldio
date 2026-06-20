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
