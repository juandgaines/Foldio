# Tutorial — Editing an encrypted vault file with an outside app

> A read-it-later walkthrough of how Foldio hands an **encrypted** file to a
> third-party editor, lets the user edit it, and turns the result back into a
> **new encrypted version** — without the editor ever seeing ciphertext or the
> master key.
>
> This is the *story* behind the decision records. For the formal decisions see
> [ADR-020](../decisions/020-external-edit-saf-documents-provider.md) (the SAF
> mechanics) and [ADR-021](../decisions/021-client-owned-file-and-version-ids.md)
> (who owns the ids). For the official Android API docs, see the References
> table at the bottom of ADR-020.

---

## 0. The problem, in one sentence

Foldio has **no built-in editor**, every file at rest is **encrypted** (AES-256-GCM under the master key), and the server is **zero-knowledge** (it never decrypts). So "let the user edit a note in their favourite editor and save it back" is genuinely tricky: we have to give a foreign app *plaintext*, take the edited *plaintext* back, re-encrypt it, and store it as a new version — all while keeping the key and the ciphertext to ourselves.

Here is the whole journey, step by step.

---

## 1. The cast (who does what)

| Player | Role |
|---|---|
| **Foldio app** | Starts the edit, builds the intent, owns the master key. |
| **The Android system** | The trusted middle-man. It mediates the file hand-off so the editor and Foldio never touch directly. |
| **`FoldioDocumentsProvider`** | Foldio's SAF *provider*. The system calls into it to read metadata and to open the document. This is where decrypt-out / encrypt-back-in happens. |
| **The editor app** (QuickEdit; see §11 for the verified-editors table) | The third party. Receives a plain file handle, edits it, closes it. |
| **`ExternalEditCoordinator`** | The brain behind the provider — does the actual decrypt-to-temp and the new-version upload. |
| **The Foldio server** | Stores ciphertext + version metadata. Adopts the ids the client generates (it can't make its own — see step 8). |

The golden rule: **the editor only ever sees a normal file.** It has no idea the bytes were encrypted a millisecond ago.

---

## 2. The big picture (one diagram)

```
 User taps "Edit"
        │
        ▼
 ┌───────────────┐   ACTION_EDIT + content:// URI + READ|WRITE grant
 │  Foldio app   │ ───────────────────────────────────────────────►  [ chooser ]
 └───────────────┘                                                        │ user picks editor
        ▲                                                                 ▼
        │                                                          ┌─────────────┐
        │  (5) new version uploaded                                │  Editor app │
        │      sealed against existing fileId                      └─────────────┘
        │                                                                 │ openFileDescriptor(uri,"rwt")
 ┌──────────────────────┐                                                 ▼
 │ ExternalEdit         │   (3) decrypt envelope ──► plaintext temp ──► fd
 │ Coordinator          │ ◄───────────────────────────────────────────────┐
 │  + FoldioDocuments   │   (4) editor writes temp, then CLOSES the fd ─────┘
 │    Provider          │       └─ OnCloseListener fires ──► (5)
 └──────────────────────┘
```

Five beats: **start → hand off → decrypt-to-temp → edit → capture on close.** Let's walk each one.

---

## 3. Step 1 — Starting the edit (the app side)

The user opens a file's action sheet and taps **Edit**. Foldio does *not* hand over a file path or the bytes. It builds a **`content://` URI** that points at the document and fires an intent:

```kotlin
// AndroidExternalEditor.edit(...)
val authority   = "${context.packageName}.edithub"
val documentUri = DocumentsContract.buildDocumentUri(authority, fileId)

val baseIntent = Intent(Intent.ACTION_EDIT).apply {
    setDataAndType(documentUri, effectiveMime)   // real MIME, derived from the extension
    addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,  // ← the editor may write back
    )
}
startActivity(Intent.createChooser(baseIntent, "Edit with…"))
```

Three things make this safe and functional:

1. **It's a `content://` URI, not a file path.** The bytes don't exist yet — they'll be produced on demand when the editor opens the URI. Nothing is decrypted just by starting the edit.
2. **The grant is temporary and scoped.** `FLAG_GRANT_*_URI_PERMISSION` gives *only the chosen editor*, *only for this task*, permission to that one document. It evaporates when the editor's task ends.
3. **The chooser lets the user pick.** We wrap it in `Intent.createChooser` so the user always chooses the editor. (We also derive a real MIME type from the file extension, because almost no app registers for `application/octet-stream` — otherwise the chooser would be empty.)

> **Gotcha learned on device:** Android 11+ hides apps you haven't declared. Without a `<queries>` block in the manifest, `queryIntentActivities` returns **zero** handlers even for `.txt`/`.jpg`, and the chooser looks empty. We added a `<queries>` entry for `ACTION_VIEW`/`ACTION_EDIT` to make handlers visible.

---

## 4. Step 2 — The hand-off (the system takes over)

The user picks an editor. The system grants that editor the scoped permission and launches it. Crucially:

- The editor talks to the **system content resolver**, never to Foldio directly.
- Foldio's provider is declared with `android:permission="android.permission.MANAGE_DOCUMENTS"`, so **only the system can bind it.** A random app can't poke our provider; it can only reach the one document the system granted it.

When the editor decides to open the file, it calls something like `contentResolver.openFileDescriptor(uri, "rwt")`. The system routes that into our provider:

```kotlin
// FoldioDocumentsProvider.openDocument(documentId, mode, signal)
val writable = mode.contains('w')   // the EDITOR chose the mode, not us
```

**This is the single most important line for understanding the editor-compatibility story:** *the editor decides* whether to open read-only (`"r"`) or read-write (`"rwt"`/`"rw"`). We can offer write (we set `FLAG_SUPPORTS_WRITE`), but we can't force the editor to use it.

---

## 5. Step 3 — Decrypt-to-temp (how the foreign app gets plaintext)

Now the interesting part. The editor wants a file handle. We have ciphertext. So inside `openDocument` we:

1. **Fetch the ciphertext envelope.** Cache-first (the file was likely just downloaded), or a fresh presigned-URL fetch from S3 on a cache miss.
2. **Decrypt it** with the shared `FileDecryptor`, reconstructing each chunk's nonce/AAD from `(fileId, versionId, chunkIndex)`.
3. **Write the plaintext to an app-private, no-backup temp** (`no_backup/edit_temp/<docId>`).
4. **Return a `ParcelFileDescriptor` pointing at that temp**, with a close-listener attached.

```kotlin
val temp = coordinator.decryptToTemp(documentId)        // ciphertext → plaintext temp
return ParcelFileDescriptor.open(temp, parseMode(mode), callbackHandler) { error ->
    // ← this lambda is the OnCloseListener; it fires when the editor closes the fd
    if (!writable || error != null) coordinator.discard(documentId)        // no version
    else { coordinator.captureNewVersion(documentId); notifyChange(...) }  // new version
}
```

What the editor receives is **an ordinary file descriptor to a plain file.** It reads and writes it like any local file. It never sees ciphertext, never sees the master key, never knows encryption was involved.

> **Two safety rails:** the plaintext temp lives in *app-private* storage only (no other app can read it), and decryption runs **off the main thread** (SAF calls the provider on a binder thread; we bridge the suspend work with `runBlocking` there). Plaintext is **never logged** — we log sizes and hashes only.

---

## 6. Step 4 — The edit (entirely in the foreign app)

The editor now does its thing. The user types, the editor saves. A **write-capable** editor that opened `"rwt"` (the `t` means *truncate*) rewrites the temp through the fd, so the new bytes land in *our* temp file — because the fd points straight at it.

A **read-only** editor (it opened `"r"`) can't do that. Its "Save" can only write a *copy* somewhere else, because it never asked us for write access. That's not a bug in Foldio — it's the editor's choice, and there's nothing we can do from our side.

This is the real-world constraint we proved on device. Only editors that have been **device-verified** in this session are listed; assumptions about other editors are explicitly out — when someone tests a new one, add a row with the date.

| Editor | Opened | Result | Verified |
|---|---|---|---|
| QuickEdit (`com.rhmsoft.edit`) | `rwt` | edits our temp → **new version** ✅ | 2026-05-27, 2026-05-28 |
| Acode (`com.foxdebug.acodefree`) | `r` | "Save a copy" only → no version ❌ | 2026-05-28 |
| Markdown Editor (`com.adeeteya.markdown_editor`) | `r` | "Save a copy" only → no version ❌ | 2026-05-27 |

**Takeaway for users:** use the **Edit** action *and* a write-capable editor — **QuickEdit is currently the only verified-write-capable editor.** Acode was previously assumed to be write-capable (it's a code editor) but device testing confirmed it opens `mode='r'` for handed `ACTION_EDIT` content URIs, same as Markdown Editor. The read-only "Open with…" path (and tapping a file in Offline Files) is for *viewing* — it grants read only, so even QuickEdit will fail its own save there with `permission denied`.

---

## 7. Step 5 — Capturing the new version (on CLOSE, not on save)

We don't try to detect "save" events — editors don't reliably broadcast them. Instead we hook **the moment the editor closes the file descriptor**, which is the one signal Android guarantees. The `OnCloseListener` fires and we branch:

- **Clean close in write mode** (`writable && error == null`) → read the (possibly changed) temp, re-encrypt it as the **next version of the same file**, then wipe the temp.
- **Read-only close, or close-with-error** → just wipe the temp. No version.

```kotlin
// ExternalEditCoordinator.captureNewVersion(docId)
uploadRepository.upload(
    source = FileSourceFile(temp, item.name, item.mimeType, dispatchers),
    parentId = item.parentId,
    baseVersionId = item.currentVersionId,   // OCC: server mints the next version
    existingFileId = item.id,                // ← seal against the EXISTING file id (step 8)
)
// …and ALWAYS wipe the temp in a finally — plaintext must not outlive the session.
```

The upload pipeline encrypts the new bytes, uploads the chunks, and the server records a new `ContentVersion`. The file's `currentVersionId` advances. Done — the edit is now a durable, encrypted version, and the only plaintext that ever existed (the temp) has been wiped.

---

## 8. The subtle part — who owns the `fileId` and `versionId`

This is the bug that cost us the most time, and the reason ADR-021 exists.

Remember step 5 decrypts using `(fileId, versionId)` to rebuild each chunk's nonce. That means **the ids are inputs to encryption** — they're baked into the ciphertext *before* we ever talk to the server. The encrypt pass even produces the SHA-256 the upload's `initiate` call needs. So:

> Under zero-knowledge, **the client must own the ids.** The server literally cannot mint them, because by the time the server hears about the upload, the bytes are already sealed against the client's ids.

Originally the server minted its own random ids and stored the file under them — while the chunks were sealed against the client's ids. Everything *looked* fine until decrypt-on-access shipped, and then **every** decrypt failed with `INTEGRITY: nonce mismatch at chunk 0`. The client could never reproduce the nonce, because it never knew the ids the server had invented.

The fix (ADR-021): the client generates `fileId` + `versionId`, sends them in the `initiate` body, and the server **adopts them**. With one asymmetry:

| Case | `fileId` | `versionId` |
|---|---|---|
| **Brand-new file** | server adopts the client's | server adopts the client's |
| **New version of an existing file** | server **keeps the existing file's id** | server adopts the client's new one |

That asymmetry is *exactly* why step 7 passes `existingFileId = item.id`. A file's id is permanent; only the version changes. If an edit sealed its new version against a *fresh* file id, the server would store it under the *existing* id, and the next decrypt would mismatch — the same bug, one layer down. Sealing against the existing id keeps the new version decryptable.

---

## 9. The full sequence, end to end

```
1. User taps Edit
2. App builds content:// URI, fires ACTION_EDIT with READ|WRITE grant, shows chooser
3. User picks a (write-capable) editor; system grants it scoped access, launches it
4. Editor calls openFileDescriptor(uri, "rwt")
5. Provider.openDocument:
      ├─ fetch ciphertext envelope (cache → S3 fallback)
      ├─ FileDecryptor: ciphertext → plaintext   (nonce from fileId‖versionId‖idx)
      ├─ write plaintext to app-private no-backup temp
      └─ return ParcelFileDescriptor(temp) + OnCloseListener
6. Editor reads/edits/saves the temp via the fd
7. Editor closes the fd → OnCloseListener fires
8. If writable & no error:
      ├─ captureNewVersion: re-encrypt temp
      │     upload(baseVersionId = current, existingFileId = item.id)
      ├─ server adopts the client's new versionId, keeps the existing fileId
      └─ notifyChange
   else: discard
9. ALWAYS: securely wipe the temp
10. Re-opening the file later decrypts the NEW version cleanly (proves the round-trip)
```

---

## 10. How to try it yourself

1. Install a **write-capable** editor — currently the only one device-verified is **QuickEdit** (`com.rhmsoft.edit`). Fossify Text Editor and others are untested; if you try one and it works (or doesn't), update the editor-compatibility table in §11 below with the date.
2. In Foldio, open a `.txt` file's action sheet → **Edit** (not "Open with…").
3. Pick the editor, change the text, **Save**, then back out.
4. Watch the log: `adb logcat -s ExternalEdit:* FileContentResolver:*`

A successful round-trip looks like:

```
external-open action=android.intent.action.EDIT ext=txt ... handlers=3 [...]
openDocument docId=… mode='rwt' writable=true        ← editor opened read-write
edit open: decrypted 31 bytes for …                  ← decrypt-to-temp worked
openDocument CLOSE … writable=true tempSizeOnClose=55 ← editor wrote back (31 → 55)
edit close: new version enqueued for …               ← new version minted
```

Then re-open the file and confirm it decrypts to the edited size (e.g. `decrypted 55 bytes`) with no `INTEGRITY`/`MALFORMED` error — that proves the new version was sealed against the right id and is fully recoverable.

---

## 11. What's deliberately NOT here (and why)

| Not built | Why |
|---|---|
| In-app editor | v1 leans on external editors; an in-app editor is a fallback if external write-back proves too unreliable. |
| "Detect the Save-As copy and re-import it" | Considered for read-only editors; fiddly and inconsistent across apps. Tracked in `docs/pending/figma-impl-gaps.md`. |
| iOS / desktop external-edit | iOS needs a File Provider extension; desktop a temp-file + watcher. Separate future implementations. |
| Per-version DEK envelope | Current model seals directly under the master key with `versionId` in the nonce — versions are already cryptographically independent. Per-version keys are future hardening. |
| Proxy file descriptor (no full plaintext on disk) | Would stream decrypt/encrypt on demand instead of writing a whole plaintext temp. Needs a seekable chunk layout. Future. |

---

## 12. One-paragraph summary

Foldio edits an encrypted file by acting as a **SAF document provider**: it hands a chosen editor a *scoped, temporary* `content://` URI, and only when the editor opens it does the provider **decrypt the ciphertext to an app-private plaintext temp** and return a normal file handle. The editor edits that temp; when it **closes** the handle, Foldio re-encrypts the result as the **next version**. Because the encryption binds each chunk to `(fileId, versionId)` *before* the server is contacted, **the client owns those ids and the server adopts them** — and a new version must reuse the file's **existing id**, or it would be undecryptable. The plaintext temp lives briefly, in private storage, off the main thread, and is always wiped. The one thing outside our control is whether a given editor opens for write — so the practical advice is: **use the Edit action with a write-capable editor.**
