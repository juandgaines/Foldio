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
