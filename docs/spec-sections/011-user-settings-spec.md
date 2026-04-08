# 11. User Settings

## 11.1 Overview

**Problem statement**
Users need control over how the app behaves — specifically around account information, network usage, local storage, and sync preferences. Settings is the control panel for the app's configurable behavior.

**Goals**
- Allow account information to be viewed and edited
- Allow the user to control sync connectivity preferences
- Allow manual sync trigger
- Allow manual cache clearing
- Allow logout

**Out of scope**
- Upload quality configuration — quality is fixed by the app
- Push notification configuration
- Theme or appearance settings

---

## 11.2 Behavioral Requirements

> **Why this matters:** Sync over mobile data has a real cost for users on metered plans. The Wi-Fi-only setting exists because users need to control when that cost is incurred, and the app cannot make that decision for them.

- The system must allow users to view their current account information
- The system must allow users to edit their account information
- The system must allow users to configure whether sync is permitted over mobile data or restricted to Wi-Fi only
- The system must allow users to manually trigger a sync at any time
- The system must allow users to clear the local cache from settings without affecting their cloud data
- The system must allow users to log out from settings

---

## 11.3 Acceptance Checklist

**Account information**
- [ ] The user's current email address is visible in settings
- [ ] The user can update their account information and the change is reflected immediately
- [ ] The updated information is persisted on the server

**Sync connectivity setting**
- [ ] Enabling the Wi-Fi-only sync toggle pauses sync immediately when the device is on mobile data
- [ ] A "waiting for Wi-Fi" indicator is shown when sync is paused due to the Wi-Fi-only setting
- [ ] When the device connects to Wi-Fi, sync resumes automatically
- [ ] Disabling the Wi-Fi-only sync toggle while on mobile data resumes sync immediately

**Manual sync**
- [ ] Triggering a manual sync shows a visible progress indicator while sync runs
- [ ] The completed state is shown when sync finishes

**Cache clearing**
- [ ] Tapping "clear cache" in settings shows a confirmation step before any data is removed
- [ ] After confirming, all local cached data is cleared
- [ ] Cloud data is completely unaffected after clearing the local cache

**Logout**
- [ ] Tapping logout returns the user to the login screen
- [ ] The session is invalidated on the server after logout
- [ ] Reopening the app after logout does not restore the session

---

---

---
