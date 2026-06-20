# F02 — Files & Folders

**Purpose.** The core surface for organizing, finding, and acting on files and folders. *(API: see A02.)*

## Content model
- Every entry is an item with a type of **FOLDER** or **REGULAR** (a regular file). Folders contain other items; regular files reference stored (encrypted) bytes.
- Names must be unique within the same parent folder; duplicates are rejected.

## Create, rename, move, delete
- Create folders at the root or nested inside other folders.
- Rename any owned file or folder (contents preserved on a folder rename).
- Move a file or folder elsewhere via an in-screen move picker; moving a folder moves all of its contents. Moving a folder into its own descendant is rejected (circular move). Items can also be moved by **drag-and-drop**.
- **Copy / paste:** an item can be copied and pasted elsewhere to duplicate it within the account.
- Delete files and folders, including non-empty folders (recursive, permanent). Deleting a folder that contains an item with an active upload is refused with a warning.

## Batch operations
- Multi-select files and folders and apply **batch delete** or **batch move**, with retry of just the failed items if some fail.
- Synchronous batch operations are atomic and capped at 100 items; large batches and folder copies run **asynchronously**, reporting progress/results over the sync stream (see F06 / A06).

## Browsing, sorting & filtering
- Toggle between **list and grid** views at any time (a client-side preference).
- **Folders always sort before files** — never overridable. Within that grouping, sort by **name**, **date**, **size**, or **type** (groups files by kind: Image → Video → Audio → Document → Archive → Other, then alphabetically); direction can be flipped.
- **Filter by file kind** (Image, Video, Audio, Document, Archive, Other) to show only regular files of that kind.
- Listings are paginated with an opaque cursor.

## Search, recents & breadcrumb
- **Search** items by name across the whole account, optionally scoped to a folder's subtree, with scope chips and a list of recent searches. Empty searches show an empty state, not an error.
- **Recents** surfaces the most recently *modified* items (reading a file does not bump it).
- A server-authoritative **breadcrumb** trail of ancestor folders lets the UI show and navigate the current path.

## Downloading & opening
- A file can be **downloaded to the device's Downloads folder** and **opened in an external app** for viewing or editing (see F04). The download goes straight to Downloads — the user is not asked to pick a destination.

## Other
- The file list and Home surface available account storage / usage (see F09).
- Tablet layouts can show a two-pane / navigation-rail browser.
- Every successful change notifies the user's other devices in real time (see F06).
