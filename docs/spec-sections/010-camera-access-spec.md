# 10. Camera Access — ❌ DISCARDED (out of product scope)

> **Status: DISCARDED (2026-06-19).** In-app camera capture was cut from the product, not
> merely deferred. There is no camera code in the app and none is planned — uploads come from
> the photo library / gallery and the device file picker (see spec 003). Users who want to
> upload a new photo or video capture it with the OS camera app and pick the result through
> the normal file/gallery picker.
>
> This file is retained as a tombstone so the section number is not silently reused and so the
> decision is discoverable. The original camera requirements are preserved below struck through
> for historical reference only — **none of them are in scope.**

---

## ~~10.1 Overview~~ *(discarded)*

~~**Problem statement** — Redirecting users to the system camera app breaks the upload flow and introduces friction.~~

~~**Goals**~~
- ~~Provide an integrated camera experience for photo and video capture within the app~~
- ~~Feed captured files directly into the upload flow without leaving the app~~

## ~~10.2 Behavioral Requirements~~ *(discarded)*

- ~~The camera experience must be fully integrated within the app — no redirect to the system/third-party camera app~~
- ~~The in-app camera must support photo capture~~
- ~~The in-app camera must support video recording~~
- ~~Captured files must enter the upload flow directly without navigating to a file picker~~
- ~~If camera permission is denied, the entry point must be disabled with guidance to enable it in settings~~

## ~~10.3 Acceptance Checklist~~ *(discarded)*

- ~~Integrated camera (in-app capture, direct-to-upload, no system camera launch)~~
- ~~Permission handling (deny disables entry point; grant re-enables it)~~
