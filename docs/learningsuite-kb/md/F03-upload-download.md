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
