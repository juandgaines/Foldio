# 10. Camera Access

## 10.1 Overview

**Problem statement**
Redirecting users to the system camera app breaks the upload flow and introduces unnecessary friction at exactly the moment the user is motivated to add content. If the user has to leave Foldio to take a photo, there is a risk they forget to return, save the file in the wrong place, or simply abandon the action.

**Goals**
- Provide an integrated camera experience for photo and video capture within the app
- Feed captured files directly into the upload flow without leaving the app

**Out of scope**
- Advanced camera features (manual ISO, shutter speed, RAW capture)
- Live video streaming
- Document scanning (desirable but not required for v1)

---

## 10.2 Behavioral Requirements

> **Why this matters:** When a user has to leave the app to take a photo and then navigate back to upload it, there are several steps where they can lose the thread — save the file in the wrong place, forget to return, or simply abandon the action. Keeping capture inside the app removes those gaps.

- The camera experience must be fully integrated within the app — the user must not be redirected to the device's system camera app or any third-party camera app
- The in-app camera must support photo capture
- The in-app camera must support video recording
- Captured files must enter the upload flow directly without the user navigating to a file picker
- If the user denies camera permission, the camera entry point must be disabled and a clear explanation must be shown with guidance to enable it in device settings

---

## 10.3 Acceptance Checklist

**Integrated camera**
- [ ] Selecting the camera upload source opens an in-app camera screen — the system camera app does not launch
- [ ] A photo captured in-app enters the upload flow directly without the user navigating to a file picker
- [ ] A video recorded in-app enters the upload flow directly without the system camera app being involved at any point

**Permission handling**
- [ ] Denying camera permission disables the camera entry point
- [ ] A clear explanation is shown alongside a link to grant permission in device settings
- [ ] Granting camera permission in settings and returning to the app re-enables the camera entry point immediately

---

---

---
