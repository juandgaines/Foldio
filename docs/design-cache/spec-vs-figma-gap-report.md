# Spec vs Figma Design Gap Report

**Date:** 2026-04-12  
**Figma File:** `p3GmbWG5ZFgHFM4BzXHzCw` (Foldio)  
**Method:** All 16 spec documents cross-referenced against every Figma section (screenshots taken of all 22 top-level frames across light and dark themes)

---

## Summary

| Severity | Count | Description |
|----------|-------|-------------|
| CRITICAL | 2 | Entire feature with no design, or spec-violating omission |
| HIGH | 7 | Missing screens or states required by spec acceptance criteria |
| MEDIUM | 9 | Missing secondary states, edge cases, or incomplete coverage |
| LOW | 5 | Minor polish, orientation variants, or implicit states |
| **Total** | **23** | |

---

## CRITICAL Gaps

### GAP-C1: File Versioning — Entire Feature Missing
**Spec:** 005-file-versioning-spec.md  
**Status:** No design exists anywhere in Figma  

The spec requires a complete version history experience:
- Version History screen/sheet listing all versions (timestamp, size, device name)
- Preview any past version before restore
- Restore version confirmation dialog
- Pin/unpin version toggle on each version entry
- Delete version confirmation dialog
- "Cannot delete current version" error message
- "Cannot delete pinned version — unpin first" error message
- Bulk cleanup confirmation dialog (destructive action)
- Cleanup results display (how many deleted)
- Entry point to version history (from File Details sheet or context menu)
- Version indicator showing which version is current

**Impact:** Versioning is a full feature in wave 4. Without designs, the presentation-dev agent has nothing to work from. This is the single largest design gap.

---

### GAP-C2: Conflict Resolution — Missing "Keep Both" Option
**Spec:** 007-conflict-resolution-spec.md, Section 7.2  
**Figma:** Sync Tab → Conflict dialog (both dark `11:2` and light `314:2`)  

The spec explicitly requires **three** resolution choices:
1. Keep local copy
2. Keep remote copy  
3. **Keep both** (forks conflicting version as "originalName (copy)")

The Figma conflict dialog shows only **two** buttons: "Keep Mine" and "Use Server". The "Keep Both" option is completely absent. This directly violates spec 7.2: *"The system must present the user with three resolution choices: keep the local copy, keep the remote copy, or keep both."*

**Impact:** Users cannot fork a conflicting file. Data loss is possible if neither version is the "right" one.

---

## HIGH Gaps

### GAP-H1: Auth — Loading States Missing
**Spec:** 001-auth-sessions-spec.md (implied by UX standards)  
**Figma:** Auth section (`309:2`)  
**Known:** Documented in `auth-figma-pending-tasks.md` as GAP-3  

No loading/spinner states for any auth button (Sign In, Create Account, Forgot Password, Reset Password). When a network call is in flight, the button should show a loading indicator and be disabled to prevent double-submission.

---

### GAP-H2: Auth — Network Error States Missing
**Spec:** 001-auth-sessions-spec.md  
**Figma:** Auth section (`309:2`)  
**Known:** Documented as GAP-4  

No network error banner/state for auth screens. When the server is unreachable or returns a 5xx, the user sees no feedback. Spec requires "clear error message" on failed login.

---

### GAP-H3: Upload Source Selection Sheet Missing
**Spec:** 003-upload-download-spec.md, Section 3.2  
**Figma:** Camera, Scan & Upload Flows (`317:2`)  

The Browse screen has a blue FAB (+) button, but no design for what happens when you tap it. The spec requires three upload sources:
- Photo library / gallery
- Device file picker
- In-app camera capture

A bottom sheet or menu showing these three options is not designed.

---

### GAP-H4: Upload Paused / Connectivity Loss States Missing  
**Spec:** 003-upload-download-spec.md, Section 3.3  
**Figma:** Camera, Scan & Upload Flows (`317:2`)  

Missing states:
- Upload paused due to connectivity loss (with "waiting" indicator)
- Upload waiting for Wi-Fi (Wi-Fi-only setting active on mobile data)
- Upload resuming after app kill / device restart
- Upload session expired / restarting state

The Figma shows upload progress in the file list and background notifications, but none of these intermediate/error states.

---

### GAP-H5: Camera — Video Recording Mode Missing
**Spec:** 010-camera-access-spec.md, Section 10.2  
**Figma:** Camera section (`317:2`)  

The spec states: *"The in-app camera must support video recording."* The Figma shows only photo capture (Take Photo → confirmation with Retake/Upload) and document scanning. There is no video recording UI — no record button, recording indicator, or stop recording control.

---

### GAP-H6: Camera — Permission Denied State Missing
**Spec:** 010-camera-access-spec.md, Section 10.3  
**Figma:** Camera section (`317:2`)  

The Figma shows the "Camera access needed" permission request with "Allow" / "Not now". But there is no design for what happens when the user denies permission:
- Camera entry point should be **disabled** (not just hidden)
- Clear explanation of why camera is unavailable
- Link/button to open device Settings to grant permission
- State after returning from Settings with permission granted (re-enable camera immediately)

---

### GAP-H7: Conflict — Version Preview Before Resolution Missing
**Spec:** 007-conflict-resolution-spec.md, Section 7.3  
**Figma:** Sync Tab conflict dialog  

The spec says: *"Both versions can be previewed before resolution."* The conflict dialog shows metadata (device, date, size) for both versions but provides no way to preview/view either version before deciding. Users are forced to choose blindly.

---

## MEDIUM Gaps

### GAP-M1: Auth — Missing Lowercase Password Rule
**Spec:** Implied by password validation rules  
**Known:** Documented as GAP-1  

Create Account and Reset Password screens show 4 password rules but omit "at least one lowercase letter" (the 5th rule required by the API).

---

### GAP-M2: Auth — Email Validation Error States Missing
**Spec:** 001-auth-sessions-spec.md  
**Known:** Documented as GAP-5  

No inline email format validation error shown on Sign In, Create Account, or Forgot Password screens.

---

### GAP-M3: Settings — Change Email Flow Missing
**Spec:** 011-user-settings-spec.md, Section 11.3  
**Figma:** Settings section (`316:2`)  

The spec requires users to edit account information (including email). The Settings screen shows "Change login password" but no "Change email" option. The spec acceptance criteria states: *"The user can update their account information and the change is reflected immediately"* and *"Updating email or password requires the user to enter their current password for verification."*

---

### GAP-M4: Settings — Manual Sync Button Missing
**Spec:** 011-user-settings-spec.md, Section 11.3  
**Figma:** Settings section (`316:2`)  

The spec says: *"The system must allow users to manually trigger a sync at any time"* and *"Triggering a manual sync shows a visible progress indicator while sync runs."* The Settings design shows sync frequency options (Every 15 min / Every hour / Manual only) but no explicit "Sync Now" button with progress indicator.

---

### GAP-M5: Storage — Full 5-Category Breakdown Missing
**Spec:** 009-storage-management-spec.md, Section 9.3  
**Figma:** Settings section (`316:2`)  

The spec requires displaying **five** categories:
1. Cloud usage (total cloud space used)
2. Downloaded files (cached file size)
3. Upload queue (upload chunks queued)
4. App cache (app-specific cache)
5. Available device storage

The Settings screen shows a storage bar with "4.2 GB of 15 GB used" and "Clear cache" with a size, but not the full 5-category breakdown. The Home Screen shows cloud storage usage but not device-level categories.

---

### GAP-M6: Storage — Low Storage Warning Before Upload Missing
**Spec:** 009-storage-management-spec.md, Section 9.3  
**Figma:** Dialogs section (`315:2`)  

The "Storage full" dialog exists, but the spec also requires a **warning before upload when storage is low** (not full): *"When device storage is below the warning threshold, a warning is shown before an upload begins — not after it fails. The user is offered the option to clear space or proceed."* This proactive warning is not designed.

---

### GAP-M7: Offline — Write Actions Disabled State Not Shown
**Spec:** 008-offline-access-spec.md, Section 8.3  
**Figma:** Home Screen offline state (`311:2`)  

The spec is very specific: *"Write actions must be made unavailable — not merely display a warning after being tapped."* The Home Screen shows an offline banner, but the FAB, context menu items (rename, move, delete), and upload entry points are not shown in a disabled state. A design should explicitly show these controls as visually disabled/grayed when offline.

---

### GAP-M8: Offline — Write Action Explanation Dialog Missing
**Spec:** 008-offline-access-spec.md, Section 8.3  
**Figma:** Not present  

*"Attempting a write action while offline shows a clear message explaining why it cannot proceed."* Even with disabled states, a tapped-while-disabled explanation is not designed.

---

### GAP-M9: Download Progress Indicator Missing
**Spec:** 003-upload-download-spec.md (implied by download flow)  
**Figma:** File Preview section (`318:2`)  

When a user taps a file that isn't cached locally, it must download before preview. The File Preview section shows a "Loading preview..." state with a spinner, but no download progress bar. For large files (up to 1 GB), a progress indicator would be expected.

---

## LOW Gaps

### GAP-L1: Auth — Session Expiry Notification
**Spec:** 001-auth-sessions-spec.md, Section 1.2  
**Impact:** Low — redirect to login is sufficient  

*"After the configured inactivity period elapses, the user is taken to the login screen."* No toast/snackbar/dialog explaining why the user was logged out is designed. The user may be confused about being returned to login.

---

### GAP-L2: Delete Folder with Active Upload Warning
**Spec:** 002-file-folder-management-spec.md, Section 2.3  
**Figma:** Dialogs section (`315:2`)  

*"Attempting to delete a folder that contains an active upload shows a warning; the delete does not proceed."* The delete confirmation dialogs exist but don't show this specific active-upload prevention warning.

---

### GAP-L3: Phone Landscape for Auth, Sync, Settings, Recents
**Spec:** 012-device-compatibility-spec.md  
**Figma:** Various sections  

Phone landscape variants exist for Home Screen and Browse, but are missing for:
- Auth screens (Sign In, Create Account, etc.)
- Sync Tab
- Settings
- Recents Tab

---

### GAP-L4: Tablet Layout for Auth Screens
**Spec:** 012-device-compatibility-spec.md  
**Figma:** Auth section (`309:2`)  

Auth screens only show phone portrait layouts. No tablet portrait or landscape variants are designed. These screens should use wider space meaningfully (centered card, side-by-side layout, etc.).

---

### GAP-L5: No Compatible External App Message
**Spec:** 004-file-preview-spec.md, Section 4.3  
**Figma:** File Preview section (`318:2`)  

The unsupported file type screen shows "Open with..." button. But the spec requires a separate state: *"When no compatible app is installed shows a clear explanatory message."* This fallback state is not designed.

---

## Previously Known Gaps (Already Tracked)

These are documented in `docs/design-cache/auth-figma-pending-tasks.md` and `docs/design-cache/extended-colors-pending-task.md`:

| Gap | Status | Blocker |
|-----|--------|---------|
| GAP-1: Missing lowercase password rule | Spec ready | Figma read-only |
| GAP-2: Reset Password screen missing | Spec ready | Figma read-only |
| GAP-3: No loading states (auth) | Spec ready | Figma read-only |
| GAP-4: No network error states (auth) | Spec ready | Figma read-only |
| GAP-5: No email validation states | Spec ready | Figma read-only |
| Extended colors light/dark variants | Blocked | Designer input needed |

---

## What IS Well Covered

The following areas have thorough Figma coverage matching spec requirements:

- **Home Screen** — All synced, active sync, offline state, phone landscape, tablet portrait/landscape
- **Browse (Files & Folders)** — List view, grid view, context menu, multi-select, empty state, error state, rename, breadcrumb, phone landscape, tablet two-pane
- **Search** — Empty, typing/results, no results, search everywhere, tablet
- **Recents Tab** — Populated, empty, tablet portrait, tablet landscape
- **Sync Tab** — Idle, active, waiting, conflicts, failed, conflict dialog, tablet
- **Dialogs** — Delete (single/multi), storage full, new folder, clear cache, local file not found, forgot passphrase, passphrase saved confirmation
- **Settings** — Main, change password, change passphrase, offline files list, sign out, delete account, tablet
- **Camera & Upload** — Permission, photo capture, document scan, upload progress, folder picker (upload/move), tablet
- **File Preview** — Image, video/audio, PDF, unsupported, file details, loading, error, tablet split-view, landscape video
- **Design System** — Colors, typography, shapes, components (both dark and light)
- **Light/Dark Themes** — Full parity across all sections

---

## Recommended Priority Order

1. **GAP-C1** (Version History) — Blocks wave 4 implementation entirely
2. **GAP-C2** (Keep Both in conflicts) — Spec violation, data loss risk
3. **GAP-H3** (Upload source selection) — Blocks upload flow entry point
4. **GAP-H5** (Video recording) — Blocks camera feature completeness
5. **GAP-H6** (Camera denied state) — Required for App Store/Play Store compliance
6. **GAP-H7** (Conflict preview) — Required for informed conflict resolution
7. **GAP-H4** (Upload paused states) — Required for reliability spec compliance
8. **GAP-H1 + H2** (Auth loading/error) — Already spec'd, just needs Figma edit access
9. **GAP-M3** (Change email) — Settings feature gap
10. **GAP-M4** (Manual sync) — Settings feature gap
11. Remaining MEDIUM and LOW gaps
