# ADR-037 — One Argon2id run per sign-in; authKey and wrappingKey split by HKDF labels

**Status:** Accepted
**Date:** 2026-11-18
**Specs:** 001 (Authentication & Sessions), 015 (Security)
**Supersedes:** UPG-001-002 (domain separation by an XOR-flipped salt)
**Related:** [ZK guide v5](../zero-knowledge-auth-guide-v5.md) §1, §6, §7 — which already specified this design; the code had drifted from it.

## Context

UPG-001 derived the two password keys with two Argon2id runs (64 MiB, t=3), separated by flipping the low bit of the salt's first byte:

```
authKey     = Argon2id(password, salt)
wrappingKey = Argon2id(password, salt XOR 0x01)
```

Two problems:

1. **The second run cost the user, not an attacker.** Each run takes ≈0.5–2 s on mid-range devices; register and login paid it twice, login's stale-cache retry four times, change-password three times. An attacker tests a password guess with one run either way — against the stored `SHA-256(authKey)` or against a cached `wrappedMasterKey`.
2. **The server picks the salt.** At `/auth/params` — a fresh device, the stale-cache retry after any 401, and every password change — a malicious or compromised server can serve `salt XOR 0x01`. The client then sends `Argon2id(password, salt XOR 0x01)` as its authKey, which *is* the wrapping key, and the server unwraps the master key. That breaks the trust boundary in ZK guide §5: the server must never see the wrapping key.

## Decision

One Argon2id run produces a 32-byte seed that never leaves `PasswordKdf`. HKDF-SHA-256 (RFC 5869, empty salt) splits it under fixed labels:

```
seed        = Argon2id(password, salt, m=64 MiB, t=3, p=1, 32 B)
authKey     = HKDF-SHA-256(seed, info = "foldio-auth-key-v1")
wrappingKey = HKDF-SHA-256(seed, info = "foldio-wrapping-key-v1")
```

- **Domain separation is a client constant.** Whatever salt the server serves, the client sends only an HKDF output; reaching the wrapping key would mean inverting HKDF.
- **`PasswordKdf.derive` returns `PasswordDerivedKeys`.** There is no API that hands out the seed, so no caller can send it by mistake.
- **Primitives:** BouncyCastle `HKDFBytesGenerator` on Android, libsodium `crypto_kdf_hkdf_sha256_*` on iOS. Both platforms are pinned to the same known-answer vectors — RFC 5869 A.3, plus end-to-end `derive` vectors computed independently with OpenSSL and Python — which is what lets an account registered on one platform sign in on the other.
- **The labels are a wire contract.** Changing one changes every account's keys. A future scheme bumps the `-v1` suffix and needs a server-side version field (see below).
- **No backend change.** The server stores `SHA-256(authKey)` and an opaque blob; how the authKey was made is invisible to it.

## Alternatives considered

- **Keep two Argon2id runs.** No security gain, double the wait, and the salt-substitution hole stays open.
- **Hash the authKey client-side on the old scheme** (unmerged `feature/hash-authkey-client-side`). It closes the hole — the server only ever sees a hash — but keeps both Argon2id runs. This ADR closes the hole and drops the run, so that branch is no longer needed.
- **`authKey = SHA-256(seed)`, wrappingKey via HKDF.** Equally secure. Two labels from one HKDF is the textbook construction and matches the ZK guide.
- **Split one 64-byte Argon2id output into halves.** Works, but separating keys by byte offset is easier to get wrong than separating them by name.
- **Version field, keep old accounts working.** Needs a backend change, and the old scheme must stay unreachable for new accounts. Not worth it: there are no production accounts.
- **Try the new scheme, fall back to the old on 401.** The old authKey is the raw Argon2id output — exactly the new seed — so a server could force the fallback and collect it.

## Consequences

- Register and login run Argon2id once; the stale-cache retry and change-password run it twice; password unlock still runs it once.
- **Breaking, by design (hard cutover).** Accounts registered before this change get 401 at login, and password unlock on an existing install reports a wrong password because the cached blob is wrapped under the old key. Re-register test accounts and clear app data on test devices.
- UPG-001-002 is superseded; `docs/backend-api/01-authentication.md` describes the split.
