# ADR-007: Asymmetric session-blob encryption — Android wraps, iOS doesn't

**Status:** Accepted
**Date:** 2026-05-11
**Context:** UPG-001 fix-loop-7 (plan item 2b) — single-blob `SessionData` refactor for `SecureTokenStorage`

## Context

`SecureTokenStorage` persists the authenticated session (access token, refresh token, user id, email) as a single `SessionData` blob (see `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/SessionData.kt`). The on-disk representation differs between platforms, and the difference is not symmetric encryption-wise:

- **Android** — `DataStore<SessionData>` writes to `<app filesDir>/foldio_session.pb`. The `EncryptedSessionDataSerializer` JSON-encodes the blob, then wraps the JSON bytes in `CryptoProvider`'s AES-256-CBC envelope (key in Android Keystore) before writing. IV (16 B) ‖ ciphertext layout, same as everything else `CryptoProvider` produces.
- **iOS** — one `kSecClassGenericPassword` item under `service = "com.plcoding.foldio"`, `account = "session.v2"`. The blob is JSON-encoded and stored **as-is** — no application-level cipher envelope.

A reasonable question is whether iOS should also wrap the blob in `CryptoProvider`-equivalent crypto (a hardware-backed key from the Secure Enclave + AES-GCM, say) before writing to Keychain — to keep the at-rest crypto path symmetric across platforms.

This ADR documents why the asymmetry is intentional and correct.

## Decision

**Keep the asymmetry.** Android wraps the blob in `CryptoProvider`'s AES envelope; iOS writes the JSON straight into Keychain. The encryption guarantee is equivalent at the platform's trust boundary; the implementation differs because the storage primitives differ.

## Why

### 1. Storage primitives are not equivalent

- `DataStore<T>` (Android) is a plain file under `context.filesDir`. Android's app sandbox protects it from other apps on a non-rooted device, but the file itself is plaintext bytes on disk. Anyone with the file can read it. **App-level encryption is therefore required** to satisfy spec 015's "session tokens encrypted at rest".
- **Keychain** (iOS) is not "a file the OS sandboxes" — it is a system service that encrypts each item at rest under a per-class key derived from the user's passcode + Secure Enclave hardware key. The OS guarantees the bytes on disk are never readable as plaintext without a passcode-unlocked Secure Enclave, even with file-system access. Items written under `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` are unsealed only after first unlock-post-boot and are never copied to iCloud Keychain / device backups.

So on iOS, "the storage layer encrypts at rest" is already the property we want. Wrapping the blob in an application-level cipher before handing it to Keychain would re-encrypt bytes that the OS is going to encrypt again — additional code without additional security.

### 2. Trust boundary, not encryption count, is what spec 015 requires

Spec 015 requires session tokens to be **encrypted at rest** under a key the device controls. On both platforms the at-rest ciphertext exists under a key that lives in dedicated cryptographic hardware:

| Platform | At-rest cipher | Key location |
|---|---|---|
| Android | AES-256-CBC (via `CryptoProvider`) | Android Keystore (StrongBox if available, TEE otherwise) |
| iOS | AES-256 (Keychain class key) | Secure Enclave |

The threat model — device theft, backup extraction, plain-disk read — is foiled equivalently on both platforms. Adding a redundant cipher on iOS would not move the trust boundary; it would only add a key Foldio has to manage on top of one Apple already manages correctly.

### 3. Symmetric "always wrap before storing" code creates a worse iOS implementation

Writing through `CryptoProvider` on iOS would require:
- An iOS `CryptoProvider` `actual` that talks to the Secure Enclave (`kSecAttrTokenIDSecureEnclaveKeystoreToken`) for AES-256-GCM.
- Lifecycle handling for the Secure Enclave key (rotation, biometric gating, fallback if the device has no Secure Enclave, etc.).
- An app-level IV/ciphertext layout we have to keep stable across releases.

…all to wrap bytes that Keychain immediately re-encrypts under its own class key. The simpler design — *let Keychain be the at-rest cipher on iOS* — is what every Apple-published auth sample does (e.g. ASWebAuthenticationSession token persistence). Following the platform idiom is also what spec 015 §15.1 calls out: "Use the platform's secure storage primitive (Android Keystore-backed AES; iOS Keychain) rather than a custom layer".

### 4. The shape we'd cargo-cult is hostile to Keychain UX

Wrapping with an app-controlled key would also mean that if the Keystore-backed wrapping key ever gets invalidated (key rotation, biometric reset on Android — Keychain on iOS does *not* invalidate items on biometric changes by default, but a custom wrapping key would), the session blob becomes unreadable and the user gets logged out unexpectedly. Letting Keychain own the encryption gets us Apple's well-tested invalidation semantics for free.

## Consequences

- Reading `SecureTokenStorage` actual files side-by-side, Android and iOS look superficially different (one decrypts, one doesn't). The KDoc in `SecureTokenStorage.kt` and both platform files explicitly call out the asymmetry so the next reviewer doesn't propose making them "symmetric" by adding crypto on iOS.
- The Keychain access group is `service = "com.plcoding.foldio"` — single-app, not shared. No Keychain access group entitlement needed.
- `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` matches spec 015's "local only" expectation: the blob is never copied off-device.
- Process death does not wipe Keychain (it persists across reinstalls if Apple ID restore is configured; uninstall always wipes). For our session-recovery UX this is the right default.

## Alternatives considered

1. **Symmetric: wrap on iOS too via Secure Enclave AES-GCM.** Rejected. Adds code + a redundant cipher; doesn't change the trust boundary. (See §3.)
2. **Asymmetric the other way: drop `CryptoProvider` on Android, rely on app-sandbox isolation.** Rejected. Android sandboxing is not encryption — a root user, an enterprise MDM dump, or an ADB backup-enabled debug build can read the file directly. Spec 015 requires actual at-rest encryption.
3. **One canonical path that goes through Keychain on iOS and Tink/Conscrypt on Android.** Rejected as scope. The existing `CryptoProvider` is the project-wide AES envelope and is used by other features (e.g. token-auth Keystore wrapping for the database passphrase). Routing the session blob through it on Android keeps the crypto surface area small.

## Related

- ADR-004: At-Rest Encryption Strategy (Android + iOS) — same pattern at the database layer (SQLCipher + Keystore-wrapped passphrase on Android; SQLCipher driver on iOS).
- ADR-005: `MasterKey` not a data class.
- ADR-006: `MasterKeyVault` + `MasterKeyStore` both required.
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/SessionData.kt` — the shared `@Serializable` blob.
- `composeApp/src/androidMain/kotlin/com/plcoding/foldio/auth/data/token/EncryptedSessionDataSerializer.kt` — Android cipher envelope.
- `composeApp/src/iosMain/kotlin/com/plcoding/foldio/auth/data/token/SecureTokenStorage.ios.kt` — iOS straight-to-Keychain path.
