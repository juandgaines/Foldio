# ADR-005: `MasterKey` is intentionally not a `data class`

**Status:** Accepted
**Date:** 2026-05-11
**Context:** UPG-001 ZK auth — fix-loop-7 review feedback question (3): *"Shouldn't MasterKey be a data class?"*

## Context

`MasterKey` in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKey.kt` wraps the 32-byte AES-256 key the user's master key resolves to. It's the most sensitive value-type in the codebase — it gates every encrypt / decrypt operation across uploads, downloads, and previews.

Today it's a regular `class` with hand-rolled `equals` / `hashCode` / `toString` and a private backing `_bytes` array that's copied defensively on construction. Reviewer asked why it isn't a Kotlin `data class`. The short answer is: every default a data class would generate makes the key material *less* safe, not more.

## Options considered

1. **Convert to `data class(val bytes: ByteArray)`.** Rejected — see decision below.
2. **Convert to `@JvmInline value class`.** Rejected — `value class` can only wrap a single primitive or another `value class`. A `ByteArray` works, but the wrapper is erased at runtime, exposing the raw `ByteArray` API surface to all callers (including `.toString()` printing array hex). Plus inline value classes don't survive crossing the iOS/JS boundaries the same way.
3. **Keep the hand-rolled class with explicit constant-time `equals` + redacted `toString` + defensive copies.** Selected.

## Decision

`MasterKey` stays a hand-rolled regular class. The auto-generated methods a `data class` would synthesize are each a regression for sensitive byte arrays:

| Synthesized | What a data class would do | Why hand-rolled is better |
|---|---|---|
| `equals()` | `bytes.contentEquals(other.bytes)` — short-circuits on first byte mismatch | Constant-time XOR-fold (`MasterKey.kt:32-40`) — no information leak via timing channel |
| `hashCode()` | `bytes.contentHashCode()` | Same as hand-rolled — no difference |
| `toString()` | `MasterKey(bytes=[1, 2, 3, ...])` — raw bytes appear in logs, crash reports, debugger watch windows | `MasterKey(<redacted>)` (`MasterKey.kt:46`) — bytes never serialised by accident |
| Constructor body | Stores caller's `ByteArray` reference as-is — caller can mutate the bytes later, internal copy of the key changes | Defensive `bytes.copyOf()` (`MasterKey.kt:11`) — caller's array can be zeroed without disturbing the master key |
| `copy()` | Generated copy exposes the internal `_bytes` directly | No `copy()` — `copyBytes()` returns a *new* defensive copy, callers can't retain a writable reference |

### What this gives up

`MasterKey` cannot participate in destructuring (`val (bytes) = masterKey`) and cannot be used as a `when` matcher's component. Neither is wanted: any code path that wants to read the bytes must call `copyBytes()` and immediately zero its temporary buffer after use. Encouraging that explicit handshake is the point.

### What it does NOT mean

`MasterKey` is not a `@JvmInline value class` either — see the rejected option above. A value class would expose the underlying `ByteArray` API surface, defeating the redacted `toString` and the defensive-copy invariant.

## Consequences

- Any reviewer who reads the class and wonders why it isn't a data class lands here. No code change.
- Future additions (e.g. zero-on-clear, secure memory regions) live inside this class without breaking callers — callers already know they only get bytes via `copyBytes()`.

## Cross-references

- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKey.kt`
- `ADR-006` — Why `MasterKeyVault` and `MasterKeyStore` are both required.
- `ADR-004` — At-rest encryption strategy (orthogonal — encrypts the SQLCipher DB, not the master key).
