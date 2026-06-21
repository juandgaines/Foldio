# 14. Reliability

## 14.1 Overview

**Problem statement**
Users trust Foldio with files that matter. An upload that silently fails, restarts from zero, or produces an opaque error erodes that trust. Reliability means the system behaves predictably under adversarial conditions — intermittent networks, process death, device restarts — without requiring the user to intervene.

**Goals**
- Uploads survive every form of interruption without restarting from zero
- Background operations respect connectivity constraints
- Failures are surfaced clearly with actionable recovery options
- The app always shows the last known good state — never a blank or loading screen for data that was previously available

**Out of scope**
- Guaranteed delivery under permanently broken connectivity (the system requires eventual connectivity to complete uploads)

---

## 14.2 Behavioral Requirements

> **Why this matters:** Mobile devices are hostile environments for long-running operations. Connections drop, the OS kills background processes, devices run out of battery mid-transfer, and users reboot their phones. The app needs to account for all of these without asking the user to restart from scratch.

- Upload progress must survive unexpected app termination and device restarts — when the app resumes, uploads must continue from where they left off, not from the beginning
- Background upload operations must only proceed when connectivity requirements are met; they must pause automatically when connectivity is lost and resume automatically when it returns
- Failed uploads must be retried automatically up to a defined maximum number of attempts; after that, the failure is surfaced clearly with a manual retry option
- The app must always display the most recently available data — the user must never see a blank or empty state for content that was previously loaded, even before a network response arrives

---

## 14.3 Acceptance Checklist

**Upload survival**
- [ ] Force-killing the app during an upload and relaunching resumes the upload automatically — the user does not need to reinitiate it
- [ ] Restarting the device during an upload resumes it automatically in the background once the device boots and has connectivity
- [ ] A background notification reflects the resumed upload after a device restart — Android shows the upload foreground-service notification with live progress while the resumed upload runs; iOS shows the BGContinuedProcessingTask pill in Control Center (ADR-014). There is no separate one-shot "resuming" toast.

**Connectivity handling**
- [ ] When network connectivity drops during an upload, the upload pauses automatically
- [ ] When connectivity returns, the upload resumes automatically without user action

**Last known state on launch**
- [ ] Opening the app before a network response arrives shows the previously loaded file structure immediately
- [ ] The screen is never blank while waiting for the network
- [ ] Once the network response arrives, the displayed state updates to reflect any changes

**Retry and failure**
- [ ] After the maximum number of automatic retries, the upload is marked as failed with a clear error message
- [ ] A manual retry button is visible after maximum retries are exhausted
- [ ] Tapping retry resumes the upload from where it left off — not from the beginning

---

---

---
