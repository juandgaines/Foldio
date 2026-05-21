---
name: kmp-encryption
description: Encrypt and decrypt data using platform secure storage (Android Keystore, iOS Keychain). Use when implementing encryption, key derivation, secure storage, or CryptoProvider in Android or KMP.
---

# KMP Encryption & Secure Storage

Best practices for end-to-end encryption and secure credential storage in Kotlin Multiplatform apps.

## Architecture Overview

**Platform-specific approach using expect/actual:**
- **Android:** Android Keystore (AES-CBC-PKCS7) for encryption + DataStore for auth tokens
- **iOS:** Keychain (CommonCrypto AES-CBC-PKCS7) + DataStore equivalent for tokens
- **Desktop:** JVM KeyStore with AES-CBC-PKCS7
- **CryptoProvider interface** — abstracts platform differences
- **DispatcherProvider integration** — main-safe crypto operations via withContext

## Key Design Rules

### AES-256-CBC Encryption

- ✓ Use **AES-256 in CBC mode with PKCS7 padding** (recommended for multiplatform compatibility)
- ✓ Generate **unique IV (initialization vector) per encryption** — prepend to ciphertext
- ✓ Use **16-byte IV** (128-bit) for CBC mode
- ✓ Never reuse IV with same key
- ✓ IV does NOT need to be secret, only unpredictable
- ✓ Prepend IV to ciphertext: `[IV (16 bytes)][Ciphertext]`
- ✓ On decrypt, extract first 16 bytes as IV, remainder as ciphertext
- ✓ **All crypto operations must be wrapped with DispatcherProvider.default** for main-thread safety
- ✗ Do not use ECB mode (reveals patterns)
- ✗ Do not reuse keys across different purposes
- ✗ **Deprecated:** EncryptedSharedPreferences (removed from security best practices)

### Key Management

- **Master key** — generated once in Android Keystore (hardware-backed if available)
- **iOS Keychain** — system-managed secure storage with same key alias pattern
- **Key initialization** — check `isKeyInitialized()` before use, lazy-initialize if needed
- **Backup exclusion** — exclude encrypted files from automatic backups on both platforms
- **Key rotation** — maintain version metadata in EncryptedData for future rotation

### Secure Storage Patterns

| Data | Storage | Encryption | Main-Safety |
|------|---------|-----------|-------------|
| Auth tokens | DataStore (Android/iOS) | AES-256-CBC via CryptoProvider | DispatcherProvider.default |
| User secrets | Encrypted file + Keystore | AES-256-CBC + IV prepending | DispatcherProvider.default |
| Cache (sensitive) | Room DB (Android) / CoreData (iOS) | Per-record CryptoProvider encryption | DispatcherProvider.default |
| Non-sensitive cache | Unencrypted DB | None | N/A |

## Directory Structure

```
core/
  domain/
    security/
      CryptoProvider.kt        # expect interface
  data/
    security/
      CryptoProvider.android.kt  # actual AndroidKeystore
      CryptoProvider.ios.kt      # actual Keychain
      CryptoProvider.desktop.kt  # actual JVM KeyStore
      CryptoModels.kt
    di/
      SecurityModule.kt        # Koin registration
```

## Cross-Referenced Skills

- **kmp-dispatcher-provider** — Use `dispatchers.default` to wrap all crypto operations in `withContext()`
- **kmp-token-management** — Secure token storage pattern (DataStore + CryptoProvider)
- **kmp-data-encryption** — Encrypting Room DB records per-field or per-entity
- **kmp-platform-specific** — expect/actual patterns for platform code
- **kmp-background-task** — Background Workers that need secret material (encrypted uploads, decrypt-on-download). See "Secret material in a Worker" section below + `kmp-background-task/examples/worker-with-key.md` for the end-to-end Flavor B pattern.

## Secret material in a Worker

If you need to use a master key, derived secret, or any cryptographic material from inside an Android `CoroutineWorker` or iOS `BGTask` handler — that runs AFTER the foreground process has died — the foreground-only `MasterKeyVault` (in-memory) is empty. The Worker MUST read from a separate hardware-backed secure-storage slot that survives process death.

### The pattern

1. **Worker-accessible key slot** in `MasterKeyStore`:
   - Android: Keystore alias with `setUserAuthenticationRequired(false)`.
   - iOS: Keychain item with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` (NOT `WhenUnlockedThisDeviceOnly` — Worker reads while screen locked).
2. **`WorkerKeyProvider`** single-injection-point class so the Worker resolves it via `KoinComponent.by inject()` — never touches `MasterKeyVault`.
3. **Foreground populates the slot** after every key derivation (login, biometric unwrap, cold-start unwrap, password change).
4. **Cancel-before-clear** at every logout / token-reuse site: `uploadRepository.cancelAllUploads()` BEFORE `masterKeyStore.clearWorkerKey()`. Reverse order lets a Worker mid-chunk-read find a missing key and fail noisily.

### Reference impl

- ADR-011 — Worker-accessible master key (the why)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/WorkerMasterKeyProvider.kt`
- `MasterKeyStore.android.kt` — `foldio_worker_master_key` Keystore alias + `enrollWorkerKey` / `unwrapWorkerKey` / `clearWorkerKey`
- `MasterKeyStore.ios.kt` — Keychain item with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`
- `kmp-background-task` skill → Flavor B section → `examples/worker-with-key.md` for the full end-to-end walkthrough

### Anti-pattern: don't reach into MasterKeyVault from a Worker

```kotlin
// ❌ WRONG — vault is empty after process death; Worker fails on first read
class UploadWorker(...) : CoroutineWorker(...), KoinComponent {
    private val masterKeyVault: MasterKeyVault by inject()
    override suspend fun doWork(): Result {
        val key = masterKeyVault.get() ?: return Result.failure()  // always null after process kill
        // ...
    }
}

// ✅ RIGHT — read from the Worker-accessible slot
class UploadWorker(...) : CoroutineWorker(...), KoinComponent {
    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()
    override suspend fun doWork(): Result {
        val key = workerMasterKeyProvider.get() ?: return Result.failure()  // user logged out
        // ...
    }
}
```

## Important Notes

- **No EncryptedSharedPreferences:** Use DataStore + CryptoProvider instead. EncryptedSharedPreferences is deprecated and should not be used in new code.
- **Async crypto:** All encrypt/decrypt operations are suspend functions. Wrap them with DispatcherProvider for main-thread safety.
- **IV management:** Prepend IV to ciphertext during storage. Extract on read before passing to decrypt.
- **Error handling:** Return `Result<T, CryptoError>` instead of throwing exceptions.

## See Also

- **examples/crypto-implementations.md** — Complete Android (Keystore), iOS (Keychain), and Desktop (JVM KeyStore) implementations
- NIST SP 800-38A: CBC Mode Specification
- OWASP Mobile Security: Secure Cryptographic Storage
