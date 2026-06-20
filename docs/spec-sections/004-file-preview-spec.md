# 4. File Preview

> **⚠️ Superseded by deviation (2026-06-02, `docs/deviations/004-preview-delegated.md`).**
> In-app native preview/playback was **descoped from the MVP**. Foldio does not render images,
> PDFs, video, or audio itself — every file is opened in a compatible external app via the
> platform "Open with" / SAF flow (`externaledit/`, ADR-020 Android, ADR-030 iOS). The
> behavioral requirements and acceptance items in §4.2/§4.3 below describe the *original*
> intent and are retained for history; the **delegated** behavior is the shipped behavior.
> What still holds as written: the "open in external app" path (BR5/BR6), the offline-cache
> behavior (§4.3 Offline preview), and the no-silent-failure requirement.

## 4.1 Overview

**Problem statement**
Users should not need to leave Foldio and open a third-party app every time they want to view a file they uploaded. Native preview for the most common file types eliminates friction and makes the app a useful daily tool rather than a transfer intermediary.

**Goals**
- Render images, PDFs, video, and audio natively within the app
- Offer to open unsupported file types in a compatible external app

**Out of scope**
- Editing files in-app
- Annotating or marking up documents
- Streaming video from the server (preview uses the locally cached copy or downloads to cache first)

---

## 4.2 Behavioral Requirements

> **Why this matters:** If the user has to leave the app and open a third-party viewer for every file they tap, Foldio functions as a transfer tool, not a storage product. Native preview for common file types is what makes the app usable day-to-day.

- The system must render image files (JPEG, PNG, WebP) natively within the app with support for pinch-to-zoom
- The system must render PDF files natively within the app, supporting both single-page and multi-page documents
- The system must play video files within the app with standard playback controls
- The system must play audio files within the app with standard playback controls
- For file types the app does not support natively, the system must offer the user the option to open the file in a compatible external app
- If no compatible external app is installed, the system must communicate this clearly rather than failing silently

---

## 4.3 Acceptance Checklist

**Image preview**
- [ ] Tapping a JPEG, PNG, or WebP file opens a full-screen image viewer within the app
- [ ] The user can pinch to zoom in and out on the image

**PDF preview**
- [ ] Tapping a PDF opens a viewer within the app
- [ ] The user can scroll through all pages of a multi-page PDF

**Video playback**
- [ ] Tapping a video file plays it within the app
- [ ] The user has access to play, pause, and seek controls

**Audio playback**
- [ ] Tapping an audio file plays it within the app
- [ ] The user can play, pause, and seek through the track
- [ ] The track duration is displayed

**Unsupported file types**
- [ ] Tapping an unsupported file type on a device with a compatible external app offers to open it in that app
- [ ] Confirming the prompt opens the file in the external app
- [ ] Tapping an unsupported file type when no compatible app is installed shows a clear explanatory message with no crash or silent failure

**Offline preview**
- [ ] A previously downloaded and cached file opens in preview while the device is offline
- [ ] A file that has not been cached shows a clear unavailable state while offline, not a generic error

---

---

---
