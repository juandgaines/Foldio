# F10 — Zero-Knowledge Encryption

**Purpose.** Foldio is zero-knowledge: the server can never read a user's content, password, or keys. This chunk describes the actual encryption model used by the app; it is a product capability, not an implementation mandate.

## Identity & keys
- **Password never leaves the device.** From the password the client derives keys with **Argon2id** (the server publishes the exact parameters — 64 MiB memory, 3 iterations, parallelism 1, 32-byte output, 16-byte salt — and the client must match them, or auth is rejected). The same password is derived twice under different salts to produce two independent values: the **auth key** sent to the server, and a **wrapping key** that never leaves the device.
- **Master key.** Each user has a 32-byte **master key**, generated on the client at registration. It encrypts all of the user's content. It exists only in memory during a session and is never written to disk in plaintext.
- **Wrapped master key.** The master key is wrapped with **AES-256-GCM** under the password-derived wrapping key (a 60-byte blob: 12-byte IV + 32-byte ciphertext + 16-byte tag) and only ever leaves the device in this wrapped form. The server stores the wrapped blob but can never unwrap it.
- **No recovery.** Because the server holds no recoverable key material, a forgotten password is unrecoverable (see F01). A password change re-wraps the *same* master key under the new password — existing files stay readable.

## Content encryption (per-version DEK envelope)
- **Per-version data key.** Every uploaded file *version* gets its own freshly generated 32-byte **data-encryption key (DEK)**. The DEK encrypts that version's chunks; the DEK itself is wrapped under the master key and sent/stored as an opaque `wrappedDek` blob. The server stores it verbatim and never interprets it.
- **Chunk encryption.** Each chunk is sealed with **AES-256-GCM** under the version's DEK. A fresh random 12-byte nonce is generated per chunk and travels with it (the wire chunk is `nonce ‖ ciphertext ‖ tag`). The chunk's authenticated data binds only the chunk's **position** (its index, the total chunk count, and whether it is the last chunk) — not the file or version identity.
- **Why the server can byte-copy.** Neither the DEK wrap nor the chunk authentication binds the file/version id. That is deliberate: it lets the server reuse a version's exact ciphertext + `wrappedDek` for **restore** and **copy** with no re-encryption, and the client still decrypts cleanly.
- **Integrity.** The client verifies a SHA-256 over the assembled ciphertext at upload, and verifies authentication tags at decryption. A wrong master key, a tampered wrap, or a swapped key/ciphertext fails loudly as an integrity error rather than producing garbage. The server runs **no** content processing (no thumbnails, transcoding, OCR, indexing, virus scan, or cross-user de-duplication), and plaintext content and file names never appear in server logs or errors.

## On-device protection
- **App lock keys.** For "remember me" and biometric unlock, a copy of the wrapped master key is protected by the device's secure hardware (Android Keystore / iOS Keychain). Two modes: a silent device-credential unlock that restores the session on cold start, and a biometric-gated unlock that requires a face/fingerprint prompt (see F01). Only one is enrolled at a time.
- **At-rest data.** Locally cached file content is encrypted at rest. Auth/session data at rest and the local database use separate device-hardware-backed encryption. Session tokens are split by sensitivity: the short-lived access token in memory, the long-lived refresh token encrypted on disk.
- **Backups.** Locally stored keys and app data are excluded from the device's automatic cloud backups.
- **Failure handling.** If decryption fails (e.g. secure storage is unavailable), the app shows a clear error and offers re-download rather than displaying corrupt content.

