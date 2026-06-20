# F07 — Conflict Resolution

**Purpose.** When two devices edit the same file concurrently, never silently discard a version; let the user choose. *(API: see A07.)*

## Detection
- Foldio uses optimistic concurrency: an edit declares the version it is based on. If the file has moved on since then, a **conflict** is detected before any overwrite occurs.
- Detection happens as early as possible — when an upload is initiated — so a doomed upload is caught before bytes are sent; a residual race at completion is also caught.
- Conflicts are surfaced to the user from the sync feed and a conflict-resolution screen. The conflict identifies both sides (the user's version and the other device's version) so the UI can show details. No version is silently discarded; at least one fully recoverable copy always survives.
- A related "deleted elsewhere" race — editing a file another device has deleted — is detected and surfaced the same way.

## The resolution choices (resolved on the client)
- **Keep mine:** re-submit the upload with an explicit **overwrite** intent. The user's version becomes current; the other device's version is preserved as history. The UI warns first, since this intentionally supersedes the other edit.
- **Keep theirs / discard:** drop the local edit. No server call is needed; the other device's version stays current.
- **Save as new (keep both):** re-upload the local copy as a **new, independent file** under a different name. Both files remain stored, accessible, and downloadable.

## After resolution
- Once resolved, no conflict indicator remains and the file returns to normal. Other devices reconcile automatically from the normal update event when the current version changes.

Resolution is entirely a client decision built on the normal upload flow plus an `overwrite` flag — there are no dedicated server "resolve" endpoints.
