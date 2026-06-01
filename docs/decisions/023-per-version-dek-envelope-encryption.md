# ADR-023: Per-version DEK envelope encryption — masterKey becomes a KEK

**Status:** Accepted.
**Date:** 2026-06-01.
**Related:** [ADR-004](./004-at-rest-encryption-strategy.md) (original at-rest encryption strategy), [ADR-011](./011-worker-accessible-master-key.md) (Worker-accessible masterKey slot — still needed, role reframed), [ADR-013](./013-persistent-temp-cipher-store.md) (persistent temp cipher store — gains one column), [ADR-020](./020-external-edit-saf-documents-provider.md) (per-version DEK was listed as future hardening — this ADR supersedes that exclusion); [zero-knowledge-auth-guide-v5 §14](../zero-knowledge-auth-guide-v5.md#14-the-per-version-dek-pivot); GitHub issues [#185](https://github.com/PL-Coding-GmbH/Foldio/issues/185) (the surfacing event), [#178](https://github.com/PL-Coding-GmbH/Foldio/issues/178) (SAF restore-race, PR #186 — orthogonal but lands together); backend [foldio-api#23](https://github.com/PL-Coding-GmbH/foldio-api/issues/23) + branch `019-per-version-dek` ("spec 019" in cross-refs is the backend-side spec on that branch, not a client `docs/spec-sections/` entry).

## Context

Foldio's content encryption (ADR-004 + spec 011) seals every chunk of every version of every file directly under the user's `masterKey` using AES-256-GCM with a deterministic HKDF-derived nonce and AAD = `(fileId, versionId, chunkIndex, chunkCount, isLastChunk)`. The decision rationale lived in [zero-knowledge-auth-guide-v5 §10–§11](../zero-knowledge-auth-guide-v5.md#10-chunked-encryption): one secret, fewer moving parts, smaller attack surface than per-file DEKs.

Two device-test cycles surfaced a structural problem with this design:

1. **Issue #185 — restore is broken under ZK.** The backend's `POST /content-items/{fileId}/versions/{versionId}/restore` endpoint creates a new version row by S3 `copyObject` of the source version's ciphertext. Under the current AAD shape, the bytes are sealed against `versionId = vSource`; the client downloads the restored version and tries to decrypt under AAD derived from `versionId = vNew`; the AEAD tag check fails. Restore corrupts every file it touches. We discovered this during the file-versioning feature's device-test sweep — the existing "file not found" failure (#178) masked it because the SAF layer short-circuited before reaching the decrypt path.
2. **No `/copy` endpoint can exist** under the same constraint. The product surface needs file/folder copy; the backend can't ship it without a way to either re-encrypt server-side (impossible under ZK) or change the envelope-identity model.

Two architectural responses were considered:

- **A. Client re-encrypts on restore/copy.** Restore becomes "client downloads source, decrypts, re-encrypts under the new envelope identity, uploads via the regular upload flow." Same for copy. Multi-second per restore on large files; megabytes of unnecessary network traffic; a 1-week client implementation that has to thread the masterKey through new code paths in the Worker. Originally filed as foldio-api#23 with four new endpoint pairs (restore-initiate/complete + copy-initiate/complete).
- **B. Per-version DEK + masterKey-as-KEK.** Move envelope identity out of the chunk AAD into a small wrapped per-version key (`wrappedDek`) that travels alongside the ciphertext on the wire. Server-side byte-copy of `(ciphertext + wrappedDek)` is then correct under zero-knowledge. Restore + copy become one-shot synchronous server operations with no plaintext leaving the device. Standard envelope-encryption pattern (Bitwarden Cipher Keys, Tresorit, AWS KMS).

We pick option B.

[ZK guide §11](../zero-knowledge-auth-guide-v5.md#11-the-decision--single-manuscript-key-vs-personal-keys-per-file) rejected per-file DEKs on three grounds. §14 (the successor section authored alongside this ADR) addresses those objections directly: "more moving parts" is now a trade we accept in exchange for ZK-correct restore + copy + AES-GCM ops-per-key hygiene + future masterKey rotation; "salt substitution" doesn't apply (the DEK is random per upload, not HKDF-derived from a server-held salt); "DEK substitution" is neutralised **downstream at the chunk-decrypt step** — a swapped `wrappedDek` either (a) was wrapped under a different masterKey and fails the unwrap tag, or (b) unwraps cleanly to a DEK that doesn't match the row's ciphertext, in which case the per-chunk AEAD tag fails. The wrap intentionally carries **no AAD binding to `(fileId, versionId)`** — that absence is what makes server-side byte-copy of `wrappedDek` valid on restore + copy. See **Decision → Crypto contracts** below and [§14 of the ZK guide](../zero-knowledge-auth-guide-v5.md#14-the-per-version-dek-pivot) for the full reasoning.

The motivation set is broader than just unblocking restore:

- **(a) Restore + copy under ZK** — the immediate blocker.
- **(b) AES-GCM 2³² ops-per-key hygiene** — under §11 the masterKey protects every chunk of every version of every file the user ever uploads. Per-version DEKs keep each DEK well under the 2³² ceiling automatically.
- **(c) Future masterKey rotation** — under §11, rotation would require downloading and re-encrypting every chunk the user owns. Under DEK, rotation rewraps the wrappedDeks; the chunks are untouched. ~60 bytes per version, kilobytes of work for a 100 GB vault.
- **(d) Future per-version revocation / per-version sharing** — both become tractable without further crypto redesign once the wrap exists.

## Decision

**Promote `masterKey` to a key-wrapping key (KEK).** It no longer encrypts file content directly. Each version of each file gets its own random 32-byte data-encryption key (DEK), generated fresh on the client at upload time. The DEK is wrapped under the masterKey into a ~60-byte `wrappedDek` blob (base64 → ~80 chars on the wire) and sent to the server on `/uploads/initiate`. The server stores it on the resulting `file_versions` row alongside the existing envelope metadata. Chunks are encrypted under the **DEK**. The masterKey only ever does two things to the DEK: wrap it on upload, unwrap it on read.

### Wire shape (one new field, two places it travels)

- **Upload initiate** — request body gains `wrappedDek: String` (required, base64, ≤ 512 chars). See [backend-api/04-upload-flow.md](../backend-api/04-upload-flow.md#step-1-initiate).
- **Version reads** — `FileVersionDto`, `VersionDownloadUrlDto`, and `DownloadDto` all gain `wrappedDek` (non-null on this backend). See [backend-api/06-versions.md](../backend-api/06-versions.md) + [backend-api/03-items.md](../backend-api/03-items.md#get-filesiddownload).

No new endpoint pairs. No initiate/complete redesign. The S3 `copyObject` call that's broken today simply needs the `wrappedDek` to ride alongside.

### Crypto contracts

- **Wrap**: `wrappedDek = base64( AES-256-GCM( plaintext = dek, key = masterKey, iv = random12, aad = <empty> ) )`
  Serialised on the wire as `nonce ‖ ciphertext ‖ tag` → base64. The wrap intentionally carries **no AAD binding to `(fileId, versionId)`** — that's what makes server-side byte-copy of `wrappedDek` into a new row valid. The DEK-substitution defense (§11's concern) is delivered downstream instead: a swapped `wrappedDek` either (a) was wrapped under a different masterKey and fails the unwrap tag, or (b) was wrapped by the same user but for different ciphertext, in which case the per-chunk AEAD tag fails at chunk-decrypt time. Either way the client gets a hard integrity error, not a silent corruption. See §14 of the ZK guide for the full reasoning.
- **Chunk encryption**: AES-256-GCM under the DEK. Per-chunk random nonce (no longer HKDF-derived). **AAD = chunk position only** — `chunkIndex` (big-endian), `chunkCount`, `isLastChunk`. No `fileId` / `versionId` in the chunk AAD. This is what makes server-side byte-copy of ciphertext valid under ZK: bytes don't carry envelope identity anymore.
- **DEK lifecycle on the client**:
  - Generated client-side at upload time (32 random bytes from a CSPRNG).
  - Held in RAM for the duration of one upload session (encrypts chunks).
  - **Never persisted in the clear.** The Worker's resumable-upload temp store ([ADR-013](./013-persistent-temp-cipher-store.md)) persists the **wrapped** blob alongside the file handle; resume unwraps it under the worker-accessible masterKey slot ([ADR-011](./011-worker-accessible-master-key.md)).
  - On read: unwrapped once per file-open (~µs cost), held in RAM for the duration of that decrypt session, discarded.

### Decrypt routing

A single code path against this backend. The backend ships against pre-production data with no legacy versions in the wild (`wrappedDek` is `@NotBlank` on initiate; non-null on every read), so the client does **not** ship a dual-path / null-fallback decrypt router. Every version it reads carries a `wrappedDek`.

(The strategic plan documented a dual-path migration as a defensive design in case the backend rolled out against production data. That path is not used here; if a future iteration ships against production data, the dual-path migration is documented in the strategic plan and would gate on `wrappedDek != null` per version.)

### What does not change

- `masterKey` generation, wrapping at rest (`wrappedMasterKey`), unwrap on login, biometric unlock, Keystore-protected DataStore — untouched.
- Worker-accessible masterKey slot (ADR-011) — still needed; role reframed from "encrypt chunks directly" to "unwrap DEKs on Worker restart."
- Persistent temp cipher store (ADR-013) — same shape; gains one column (`wrapped_dek` alongside the file handle).
- Password change flow — masterKey never rotates on password change; no file work.
- Everything above the crypto core: session/auth, upload orchestration, SSE, batch upload aggregator, Sync feed, External Edit, decrypt-on-access viewer, Offline Files, version history UI, navigation, design system, Room infra — unchanged.
- The crypto primitives themselves — same AES-256-GCM, same platform libraries (BouncyCastle/JCE on Android; libsodium on iOS). HKDF disappears from the chunk path (it stays on the auth/KEK derivation path).

## Consequences

### Positive

- **Restore is correct under ZK.** Server byte-copies `(ciphertext + wrappedDek)`; client decrypts the new version as it would any other. Single sync API call. Closes #185.
- **Copy is possible under ZK.** New `POST /files/{sourceFileId}/copy` endpoint — sync 200 for files, async 202 for folders. Server byte-copies `(ciphertext + wrappedDek)` into the destination's first version row. No client re-encryption.
- **AES-GCM ops-per-key hygiene is solved as a side effect.** Each DEK protects one version's chunks (≤ ~209 chunks at the 1 GB / 5 MiB chunk limit) — vastly under the 2³² ceiling.
- **Future masterKey rotation becomes tractable.** Rewrap the wrappedDeks; the chunks are untouched. The Sec-Pol "no rotation" stance from §11 is no longer load-bearing.
- **Per-version revocation and per-version sharing become tractable** without further crypto redesign — both are unlocks of the wrap design, not new primitives.
- **The §11 attack-surface objections are addressed, not ignored.** Salt-substitution is not in the design (no HKDF on the chunk path). DEK-substitution is caught by the AAD-bound wrap. The original "fewer moving parts" win is the only concession.

### Negative

- **More moving parts on the wire and at rest.** One new column server-side (`wrapped_dek`). One new field on initiate + on read DTOs. Two new client-side crypto helpers (`wrapDek` / `unwrapDek`). One new column in the Worker temp store ([ADR-013](./013-persistent-temp-cipher-store.md)). A backend schema migration.
- **Single decrypt path means no client-side fallback.** A bug in `wrappedDek` plumbing — say, a backend endpoint that forgets to return the field — surfaces as a runtime AEAD-tag failure on the affected version, not a partial-success. The client PR's integration tests must cross every version-read endpoint (list, get-current, get-by-id, download-url) to confirm the wrap is plumbed end-to-end.
- **AAD shape change must produce byte-identical bytes on Android and iOS.** Cross-platform parity test is mandatory; any drift (endianness, length-prefix, padding) makes chunks fail to round-trip across devices.
- **In-flight migration window** for uploads at the moment of app update. The Worker temp store schema bump must handle pre-update records (no `wrappedDek`) and post-update records (with `wrappedDek`). One unit test pins the contract.
- **§11 is preserved in the ZK guide as design-history, not removed.** The guide is now longer and the §11→§14 transition needs to be read in order. Mitigated by the §1 callout and the §11 "Superseded as of 2026-06-01" header pointing forward.

### Neutral

- The decrypt path is exactly one AES-GCM unwrap longer than before (microseconds per file-open). Imperceptible.
- Storage cost on the server is +~60 bytes per `file_versions` row. Negligible.
- The masterKey lives in the same RAM slot for the same lifetime; biometric unlock, password change, screen-off timeout — all unchanged.
- PR #186 (the SAF restore-race fix, #178) is orthogonal to this crypto change and ships in the same client PR by convenience, not by dependency. The race fix would be valid against either crypto architecture; it makes sense to land them together so restore lands "race-fixed and ZK-correct" in one shot.

## Migration

**Greenfield rollout — no dual-path on the client, no forced re-encryption of existing data.**

The backend's `019-per-version-dek` branch ships against a pre-production server with disposable data. `wrappedDek` is `@NotBlank` on `/uploads/initiate` and non-null on every read. The client always sends `wrappedDek` and always unwraps it on read. There is no legacy-format version to fall back to in this rollout.

If a future iteration ships against production data, the dual-path migration design lives in the strategic plan: route by `wrappedDek != null` per version; legacy versions decrypt via the §11 masterKey-direct path; new uploads via the §14 DEK path. Both paths would coexist in the codebase indefinitely; the legacy path fades naturally as users delete/replace versions or as `/versions/cleanup` runs. The Worker temp-store schema bump described above handles the in-flight window in either case.

## Sequencing

1. **Backend lands first** (owner-driven, branch `019-per-version-dek` on foldio-api). Schema migration + accept `wrappedDek` on initiate + return on every read DTO + byte-copy `wrappedDek` on `/restore` + new `POST /files/{id}/copy` + new `GET /files/copy-async/{operationId}`. Backend can ship ahead of the client safely — the field sits unread until the client side lands.
2. **API contract docs land alongside** the backend (`docs/backend-api/*.md` + this ADR + ZK guide §14). This commit is that step.
3. **Client PR lands second.** Crypto core (`wrapDek`/`unwrapDek` helpers; AAD shape change; DEK parameter on the chunk cipher); upload pipeline generates + sends DEK; download pipeline unwraps DEK; Worker temp-store schema bump; spec 015 + spec 005 rewrites. Cross-version restore round-trip + cross-file copy round-trip + Worker-resume tests as the headline integration tests. PR #186 (the SAF restore-race fix) extends in-place to land together.
4. **Client cannot land ahead of backend** — would send a field the backend ignores, and restore would still be broken.

## Out of scope (this ADR)

- Per-version DEK envelope **rotation** / per-version **revocation** / per-version **sharing** — the architecture enables these but the UI/UX is future work.
- Proxy-FD streaming edit (ADR-020 future hardening — still out of v1).
- Removing the §11 / pre-§14 decrypt path from the codebase if a future iteration ships dual-path — both paths would live indefinitely.
- Backend-side audit of every version-read endpoint to confirm `wrappedDek` is plumbed through every DTO surface (the owner's backend PR covers this; the client PR's integration tests catch any missing endpoint as an AEAD-tag failure).
- The strategic-plan-level "dual-path migration" — not in this rollout; deferred to a future ADR when production-data migration becomes relevant.

## References

- [zero-knowledge-auth-guide-v5 §14 — "The per-version DEK pivot"](../zero-knowledge-auth-guide-v5.md#14-the-per-version-dek-pivot) — full architectural exposition, library metaphor, threat-model delta.
- [backend-api/04-upload-flow.md — initiate `wrappedDek` field](../backend-api/04-upload-flow.md#step-1-initiate).
- [backend-api/06-versions.md — `FileVersionDto`, restore, `/fork` successor](../backend-api/06-versions.md).
- [backend-api/03-items.md — `POST /files/{id}/copy`, `GET /files/copy-async/{id}`, `/files/{id}/download` `wrappedDek`](../backend-api/03-items.md#post-filessourcefileidcopy).
- [ADR-011 — Worker-accessible masterKey](./011-worker-accessible-master-key.md).
- [ADR-013 — Persistent temp cipher store](./013-persistent-temp-cipher-store.md).
- [ADR-020 — External-Edit via SAF; per-version DEK was listed there as future hardening](./020-external-edit-saf-documents-provider.md).
- [GitHub Foldio#185 — the issue that surfaced the restore-flow ZK incompatibility](https://github.com/PL-Coding-GmbH/Foldio/issues/185).
- [GitHub foldio-api#23 — original "client re-encrypts" backend issue; reshaped 2026-06-01 to this design](https://github.com/PL-Coding-GmbH/foldio-api/issues/23).
