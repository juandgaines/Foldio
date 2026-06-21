# 3. Upload & Download

## 3.1 Overview

**Problem statement**
Mobile file uploads are inherently unreliable. A user uploading a 600 MB video can lose all progress due to a tunnel, a dropped Wi-Fi signal, a phone call, or the OS killing the app to reclaim memory. Restarting from zero is not just frustrating — on metered connections it is a real cost. The system must treat interrupted uploads as a normal operating condition, not an error state.

**Goals**
- Support uploads up to 1 GB from gallery and file picker
- Resume interrupted uploads from the last confirmed chunk
- Survive app kill and device restart without losing progress
- Show visible progress including when backgrounded
- Allow cancellation at any point
- Support download to local cache for offline access

**Out of scope**
- Uploads that originate while offline (no write queue in v1)
- Parallel multi-file uploads (sequential queue in v1)
- Direct client-to-storage transfer — all uploads go through the backend
- Document scanner upload source (desirable but not required for v1)

---

## 3.2 Behavioral Requirements

> **Why this matters:** Getting files into the cloud reliably is the app's primary job. An upload that restarts from zero after a dropped connection, or one that fails silently and leaves the user unaware, makes the product untrustworthy for anything important.

- The system must allow users to upload files from the photo library or gallery
- The system must allow users to upload files using the device file picker, supporting any file type
- The system must support uploading files up to 1 GB in size
- The system must allow the user to cancel an upload or download that is in progress at any point
- Uploads must resume from where they left off when interrupted by connectivity loss or process termination — not from the beginning
- The system must show the user progress feedback during an active upload
- The system must show a progress notification for uploads running in the background, visible without the app being open
- The system must make the uploaded file available in the correct folder immediately after the upload completes, without requiring a manual refresh

---

## 3.3 Acceptance Checklist

**Successful upload**
- [ ] A file selected from the gallery begins uploading and shows a progress indicator
- [ ] A file selected via the file picker begins uploading and shows a progress indicator
- [ ] When an upload completes, the file appears in the correct folder immediately without a manual refresh
- [ ] The file is accessible and previewable after upload completes

**Background progress**
- [ ] When the user navigates away during an active upload, a progress notification appears in the notification drawer
- [ ] The notification updates with current progress while the upload continues
- [ ] The notification shows completion when the upload finishes and clears after a short delay

**Cancellation**
- [ ] An in-progress upload can be cancelled at any point
- [ ] After cancellation, the partially uploaded file does not appear in the file list
- [ ] No error state is shown after a user-initiated cancellation

**Resume after connectivity loss**
- [ ] When the network drops during an upload, the upload pauses and shows a waiting state
- [ ] When connectivity is restored, the upload resumes automatically
- [ ] Progress continues from where it stopped, not from zero

**Resume after app kill**
- [ ] Force-killing the app during an upload and relaunching resumes the upload automatically
- [ ] The user sees the upload still in progress and does not need to reinitiate it

**Resume after device restart**
- [ ] Restarting the device during an upload resumes the upload automatically in the background after boot
- [ ] A background notification indicates the upload is resuming

**Maximum retries**
- [ ] After the maximum number of automatic retries are exhausted, the upload is marked as failed
- [ ] A clear error message is shown with a manual retry option
- [ ] Manual retry resumes from where the upload left off, not from the beginning

**Session expiry**
- [ ] When an upload session has expired, the system initiates a new session automatically
- [ ] The user sees a restarting state, not an error

**Wi-Fi-only setting**
- [ ] When Wi-Fi-only is enabled and the device switches to mobile data mid-upload, the upload pauses
- [ ] A "waiting for Wi-Fi" indicator is shown, not an error
- [ ] When the device returns to Wi-Fi, the upload resumes automatically

**Storage full** *(two distinct cases — see §3.4)*

_Cloud quota exceeded_ (the common case — the account's cloud allowance is full):
- [ ] When `POST /uploads/initiate` returns `409 STORAGE_QUOTA_EXCEEDED`, the upload fails fast (it does not start streaming chunks)
- [ ] A quota-recovery overlay is shown with the storage breakdown and clear-space actions
- [ ] The user frees cloud space (delete files / remove versions) and re-initiates the upload — the session is **not** preserved across a quota failure (per ADR-031)

_Device storage full_ (no room on the device for the temp/cache bytes):
- [ ] A write failure to local storage surfaces as a transient error and is retried; the OS, not the app, is the backstop here

---

## 3.4 Implementation Notes

**Chunk size constraints**

Chunk sizes are server-dictated, not client-chosen. The `POST /api/v1/uploads/initiate`
response includes a `chunkSize` field that the client must use. Constraints:

| Constraint | Value |
|-----------|-------|
| Default chunk size | 5 MB (5,242,880 bytes) |
| Minimum chunk size | 5 MB (except the last chunk, which may be smaller) |
| Maximum chunk size | 10 MB (10,485,760 bytes) |

Every chunk upload (`PUT /uploads/{uploadId}/chunks/{chunkIndex}`) must include an
`X-Chunk-Checksum` header with the format `sha256:<hexstring>` containing the SHA-256
hash of that chunk's binary data. The server rejects chunks with missing or mismatched
checksums (`400 CHUNK_CHECKSUM_MISMATCH`).

**Download URL TTL**

`GET /api/v1/content-items/{fileId}/versions/{versionId}/download-url` returns a presigned
URL with a **15-minute TTL** (the `expiresAt` field indicates the exact expiry). This is a
**version-specific** endpoint — the client can download any version of a file, not just the
current one (used by version restore/preview as well as normal opens). The client must handle
URL expiry gracefully for large or slow downloads — if the download has not completed before
the URL expires, the client requests a fresh URL and resumes (Range request) or restarts the
download.

> Implemented in `downloads/data/DownloadApiService.kt` (`getDownloadUrl`). The earlier
> `GET /api/v1/items/{id}/download` form is not used by the client.

**Cloud quota recovery**

Cloud-quota exhaustion is detected at session initiation: `POST /api/v1/uploads/initiate`
returns `409 STORAGE_QUOTA_EXCEEDED`. This is **terminal** for that upload attempt — the
client surfaces a quota-recovery overlay (storage breakdown + clear-space CTAs) and the user
must free space and re-pick/re-initiate. The temp ciphertext for the failed attempt is not
retained. See `docs/decisions/031-quota-exceeded-upload-recovery.md` for the full flow
(`quotarecovery/` feature, `QuotaRecoverySignal` + `GlobalQuotaRecoveryHost`).

---
