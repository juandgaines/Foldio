# F04 — Opening & Editing Files

**Purpose.** Let users view and edit their files using the apps already installed on the device. **Foldio has no in-app file viewer/renderer** — there is no built-in image, PDF, video, or audio preview. Files are decrypted locally and handed to an external app. *(API: see A03.)*

> **MVP / shipped-state note.** In-app **Preview** was specified but **not implemented** — it was deliberately pivoted to the OS ("open in external app"). Treat any "in-app preview" reference in older specs as out of scope.

## View, edit, and export
- **Open / view:** the app decrypts the file to a temporary location and opens it in a compatible external app (a system "view" action). If no compatible app is installed, the user gets a clear message — never a silent failure.
- **Edit with save-back:** a file can be opened for editing in an external app. When the user finishes and the file was modified, Foldio reads the changed bytes back, re-encrypts them, and uploads them as a **new version** of the file (using the file's current version as the edit base, so a concurrent change is caught as a conflict — see F07).
- **Download out:** a file can be downloaded to the device's **Downloads folder** for use outside the app (separate from the offline cache). The file goes straight to Downloads — the user is not asked to pick a destination.
- Large files prompt a download-confirmation gate before opening/editing, so the user controls when big transfers happen.

## Platform support
- **Android:** view, edit-with-save-back, and download-to-Downloads are all available.
- **iOS:** external view/edit is **out of scope in v1** (a no-op); offline download still functions.

## Offline behavior
- A file that has already been downloaded/cached can be opened offline.
- A file that is not cached shows a clear "unavailable offline" state rather than an error (see F08).

## Encryption note
- Files are only ever decrypted into a temporary, controlled location at the moment of opening; plaintext is not persisted in the regular cache (see F10).
