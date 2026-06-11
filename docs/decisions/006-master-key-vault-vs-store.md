# ADR-006: `MasterKeyVault` (in-memory) AND `MasterKeyStore` (Keystore/Keychain) are both required

**Status:** Accepted
**Date:** 2026-05-11
**Context:** UPG-001 ZK auth — fix-loop-7 review feedback question (5): *"You should explain why we need an MasterKeyVault in memory implementation… why do I have these two implementations?"*

## Context

After the ZK auth retrofit, the master key has two homes:

- **`MasterKeyVault`** (`core/domain/crypto/MasterKeyVault.kt` — `InMemoryMasterKeyVault` impl). Holds the *unwrapped* 32-byte master key in process memory as a `MutableStateFlow<MasterKey?>`. Lifetime = the authenticated session.
- **`MasterKeyStore`** (`core/domain/crypto/MasterKeyStore.kt` — Android `AndroidMasterKeyStore`, iOS `IosMasterKeyStore`). Holds the *wrapped* master key on disk, encrypted under a hardware-backed Keystore (Android) / Keychain (iOS) key. Lifetime = the device's app install.

A reasonable question is whether the vault should be eliminated and all reads should hit `MasterKeyStore` directly. This ADR documents why both are required.

## Decision

Both layers stay. They solve different problems and removing either is a regression.

### Why an in-memory vault

1. **Hot-path performance**. The KMP content-encryption layer derives per-file or per-chunk keys from the master key on every upload / download / preview. The chunked-upload pipeline encrypts 64 KB chunks at ≥30/s (UPG-001 §uploads spec). Per-call cost:
   - Vault access: dereference a `StateFlow` → sub-millisecond.
   - Keystore unwrap: AES-GCM decrypt under a hardware-backed key → ~5-20 ms on Android, ~3-10 ms on iOS Secure Enclave.

   A 30 chunk/s pipeline would spend 150-600 ms of every wall-second just unwrapping the same master key over and over. The vault holds the raw bytes in heap so derivations are constant-time and trivially below the budget.

2. **Reactive cold-start gate**. `MainViewModel.uiState` combines `vault.isUnlocked: StateFlow<Boolean>` with `sessionManager.isLoggedIn` to decide routing (`LoggedInLocked` vs `LoggedInUnlocked`). A StateFlow over an in-memory holder gives synchronous reads + structured concurrency. A StateFlow over a suspend-only Keychain read would either deadlock the composition or force every observer to handle a `Loading` state in the middle of every navigation decision.

3. **Process-death wipe is the right default**. The vault holds the unwrapped key only while the process is alive. Process death = vault gone. There's no "data at rest" risk because the vault never writes to disk.

### Why a persistent Keystore store

1. **Cold-start unlock UX**. Without `MasterKeyStore`, every cold start would force the user to re-derive the master key from password — defeats the "remember me" baseline UX every other auth-gated app provides. The store wraps the master key under a hardware-backed AES key so the OS-encrypted blob survives process restart.

2. **Two operational modes**. `EnrolmentKind.DEVICE_CREDENTIAL` enables silent unwrap on cold start (the default "remember me" path). `EnrolmentKind.BIOMETRIC` is the opt-in tighter mode where unwrap routes through `BiometricPrompt` / `LocalAuthentication`. The mode is a property of the store, not the vault — the vault just receives whatever bytes the unwrap produced.

3. **Logout clears it deterministically**. On logout, `masterKeyStore.clear()` removes the wrapped blob from Keystore. `vault.clear()` zeroes the in-memory copy. The two clears in sequence guarantee no residual master key after sign-out — neither in heap nor on disk.

## Why not "just Keystore"?

The recurring proposal: drop the vault, hit Keystore every time. Three objections:

1. **Performance**: see point (1) above.

2. **No security gain**. A process with arbitrary code execution can either:
   - Read the vault's heap directly, OR
   - Call `masterKeyStore.unwrap()` from the same process — the wrap key requires no biometric for DEVICE_CREDENTIAL enrolments, so the bytes come out unchanged.

   The vault and the store have the same effective trust boundary against a compromised process. Heap inspection on a rooted device, or hardware-side-channel attacks on a non-rooted one, are the actual threats — neither is mitigated by removing the in-memory copy.

3. **Heap presence is unavoidable**. Every call to `passwordKdf.derive(...)` or AES-GCM encrypt requires the raw key bytes in CPU registers, which means they're in heap during the call. A vault-less design would have the bytes in heap for milliseconds per call instead of for the session — but they're still in heap. Net "exposure window" is similar; the API surface that callers reach for is the only thing that changes.

## Why not "just vault"?

Cold-start would require the user to re-type their password every time the OS swaps the app out of memory. That's the original ZK design before the fix-loop-2 retrofit. Users called it broken (`feedback_session_retention` / fix-loop-2 #3). The store exists to fix that.

## Consequences

- Reviewers asking "isn't this duplication?" land here. No code change.
- New crypto call sites should always read from `MasterKeyVault`, never `MasterKeyStore` (the latter is a recovery path only — the cold-start gate calls `unwrap()` once per app launch).
- `vault.clear()` and `masterKeyStore.clear()` MUST be paired at every session-loss site (logout, token reuse, inactivity expiry, password change).
- **Ordering invariant (#230):** at every session-loss site, `sessionManager.clearSession()` MUST run **before** `vault.clear()`. Rationale: `MainViewModel.uiState` combines `isLoggedIn` and `vault.isUnlocked` and its `when` short-circuits on `!isLoggedIn` (→ `NotLoggedIn` → Login). If the vault is cleared first while `isLoggedIn` is still `true`, the combine emits a transient `LoggedInLocked(hasBiometricEnrolment=true)` and the root router flashes the biometric-unlock screen on the way to Login. Clearing the session first guarantees `isLoggedIn=false` is observed no later than `vaultUnlocked=false`, so a session-loss never flashes a re-prompt screen. Both local clears still precede any network call, preserving the "tear down even if the server is unreachable" guarantee. Reference impl: `AuthRepositoryImpl.logout()`.

## Cross-references

- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyVault.kt`
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.kt`
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/MainViewModel.kt` — gate routing.
- `ADR-005` — Why `MasterKey` isn't a `data class`.
