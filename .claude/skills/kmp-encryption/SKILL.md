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

## Important Notes

- **No EncryptedSharedPreferences:** Use DataStore + CryptoProvider instead. EncryptedSharedPreferences is deprecated and should not be used in new code.
- **Async crypto:** All encrypt/decrypt operations are suspend functions. Wrap them with DispatcherProvider for main-thread safety.
- **IV management:** Prepend IV to ciphertext during storage. Extract on read before passing to decrypt.
- **Error handling:** Return `Result<T, CryptoError>` instead of throwing exceptions.

## See Also

- **examples/crypto-implementations.md** — Complete Android (Keystore), iOS (Keychain), and Desktop (JVM KeyStore) implementations
- NIST SP 800-38A: CBC Mode Specification
- OWASP Mobile Security: Secure Cryptographic Storage
