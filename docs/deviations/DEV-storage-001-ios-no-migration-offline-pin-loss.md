# Deviation DEV-storage-001 — iOS storage relocation ships without a migration; upgraders lose offline pins

**Status:** Active (since 2026-07-15)
**Deviates from:** `docs/spec-sections/008-offline-access-spec.md` — *"Files previously downloaded to the device must remain fully accessible while offline."*
**Related ADRs:** ADR-036 (iOS storage layout — Documents reserved for user-visible artifacts)
**Filed by:** PR #371 (`fix/ios-storage-layout`), Phase 7 acceptance
**Severity:** Minor — one-time, upgrade-only, pre-GA scope

## Context

ADR-036 moves every private artifact out of iOS `Documents/` into `Library/Application Support/<bundle-id>/`, because `Info.plist`'s `UIFileSharingEnabled` + `LSSupportsOpeningDocumentsInPlace` (added in #298) expose the **entire** `Documents` directory in Files → On My iPhone → Foldio — including the SQLCipher DB, the session blob, and decrypted plaintext. Apple states the precondition as an ordering ([Tech Talk 204](https://developer.apple.com/videos/play/tech-talks/204/)) and DTS confirms there is no hide-after-the-fact option ([forum 132021](https://developer.apple.com/forums/thread/132021)), so relocation is the only fix.

Among the moved artifacts are `download_cipher_cache/` (the "Available offline" pinned cipher store) and `session.preferences_pb`.

## Decision

**Ship the relocation with no migration.** New paths only; nothing is copied forward. The maintainer's explicit call: *"wipe and reset. I won't migrate files, I'm going to delete the app instead."*

`IosAppDirectories.sweepLegacyDocuments()` best-effort deletes the now-orphaned `Documents/` residue on first launch.

## The deviation

An upgrader who does **not** delete the app is logged out (the session blob moved) and must re-download their offline pins (the cipher cache moved).

The AC bites in one specific case: a user with offline pins who upgrades **while offline** — a tunnel, a flight, no signal. Login requires network, so they cannot re-authenticate, and they cannot reach files they could reach a moment before the upgrade. It resolves the moment they are online again.

### The loss comes from the path change, not the sweeper

Worth stating precisely, because it looks like the sweeper's fault and isn't: `IosFileDownloadCacheStore` now resolves `IosAppDirectories.appSupport()`, so the old pins under `Documents/` are **unreachable regardless of whether the sweeper deletes them**. Shipping the sweeper inert would leave stale bytes visible in Files — the exact bug ADR-036 exists to fix — *and still lose the pins*. The sweeper only reclaims bytes nothing can read anymore; it is orthogonal to this deviation.

## Rationale

1. **A migration is the riskiest possible code.** It runs before Koin resolves the DB/session singletons, it moves an encrypted database plus its `-wal`/`-shm` sidecars, and a partial failure is unrecoverable. That risk is carried by every user, forever, to serve a one-time upgrade window.
2. **Everything lost is re-derivable.** Pins re-download; the session re-authenticates. Nothing is user-generated, and nothing is unsynced — Foldio has no offline write queue (v1), so the local DB is a cache of server state, not a source of truth. Version history on the server is untouched (spec-016 explicitly holds — see acceptance note below).
3. **Pre-GA scope.** The affected population is TestFlight/dev installs. The maintainer, the only real install base today, is deleting the app.
4. **Precedent.** Firefox iOS shipped `AdsClientDocumentsDirectoryMigration.swift` to *delete* leaked DBs out of `Documents` rather than migrate them.

## Scope — what this does NOT deviate from

- **spec-016 (Data Durability): no violation.** The guarantee is about the *server* record ("version history never auto-deleted from the server"; "local eviction removes cached bytes only — records retained"). The local DB is a cache; wiping it and re-syncing is a session reset, not a permanent removal. The server-side record is untouched.
- **Steady state is unaffected.** Post-upgrade, offline access behaves exactly as specified. This is a one-shot transition cost, not an ongoing behaviour change.
- **Fresh installs never hit it** — there is nothing to sweep.

## Revisit if

- Foldio reaches GA / a real install base with offline pins. Then a migration (or at minimum: preserve `session.preferences_pb` so upgraders stay logged in and can re-download) becomes worth its risk.
- An offline write queue is added — at that point the local DB stops being a pure cache and rationale #2 collapses.

## Open product question

Whether pre-GA, TestFlight-only impact is acceptable as-is is a **product call, not an engineering one**. Flagged to the maintainer; this record exists so the decision is explicit rather than absorbed silently.
