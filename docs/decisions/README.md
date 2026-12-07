# Architecture Decision Records

Numbered records of significant technical decisions. Read when you need to understand WHY something was built a certain way.

## Decisions

| # | Decision | Status | Specs |
|---|---|---|---|
| [001](001-knowledge-tracking-system.md) | Knowledge tracking uses Claude Code's official three-layer system | Accepted | N/A |
| [002](002-agent-team-architecture.md) | Agent team architecture (8 agents, 5 phases) | Accepted | N/A |
| [003](003-root-column-not-nested-scaffolds.md) | Root layout is a Column with NavHost + FoldioBottomBar (no nested Scaffolds) | Accepted | N/A |
| [004](004-at-rest-encryption-strategy.md) | At-rest encryption (SQLCipher + Keystore/Keychain) on both platforms | Accepted | 015 |
| [005](005-master-key-not-data-class.md) | `MasterKey` is intentionally not a data class | Accepted | 015 |
| [006](006-master-key-vault-vs-store.md) | `MasterKeyVault` (in-memory) and `MasterKeyStore` (Keystore/Keychain) are both required | Accepted | 015 |
| [007](007-session-storage-encryption-asymmetry.md) | Session blob: Android wraps in `CryptoProvider`, iOS writes straight to Keychain | Accepted | 015 |
| [016](016-upload-progress-aggregators.md) | Two upload-progress aggregators (batch vs sync); in-flight progress is local-only | Accepted | 003, 006 |
| [030](030-ios-external-edit.md) | iOS External-Edit: QuickLook view + share-sheet open-with now; File Provider extension for true write-back later | Accepted | 004, 005, 007, 015 |
| [031](031-quota-exceeded-upload-recovery.md) | Quota-exceeded upload recovery: terminal 409, global overlay, full-`cancel()` teardown, optimistic-removal, fresh-VM, defensive SSE | Accepted | 003, 009, 014 |
| [032](032-cross-feature-boundaries-and-edit-open-error.md) | Cross-feature boundaries + edit-open error surfacing | Accepted | 002, 004 |
| [033](033-name-collision-resolution-model.md) | Name-collision resolution (upload/move/rename): Replace / Keep both / Skip off the typed 409 | Accepted | 002, 003, 005, 016 |
| [034](034-offline-edit-and-conflict-online-vs-offline.md) | Offline vs online edit save-back & conflict resolution: WorkManager as the offline-pending signal, local-edit-wins, durable temp, idempotent completion | Accepted | 005, 006, 007, 008, 016 |
| [035](035-ios-background-transfer-urlsession.md) | iOS upload/download on a background `URLSession` (not BGTaskScheduler+Ktor); Koin-bg-init + single-flight fixes; force-quit/reboot/live-progress iOS limits | Accepted | 003, 008, 014 |
| [036](036-ios-storage-layout.md) | iOS storage layout: `Documents` reserved for user-visible artifacts (`Downloads/` only); App Support = `filesDir`, tmp = plaintext staging; directory-level backup exclusion re-applied every launch | Accepted | 003, 008, 009, 015, 016 |
| [037](037-single-argon2id-hkdf-key-split.md) | One Argon2id run per sign-in; `authKey` + `wrappingKey` split by HKDF-SHA-256 labels (closes server salt-substitution; hard cutover for pre-existing accounts) | Accepted | 001, 015 |
| [038](038-local-dek-replaces-worker-master-key.md) | Background work holds a per-file `localDek` (DEK sealed by one Keystore / Secure Enclave key), never the master key; DEVICE_CREDENTIAL + worker master-key slots removed (supersedes ADR-011) | Accepted | 003, 008, 014, 015 |

> Note: this table is not exhaustive — ADRs 008–015 exist as files but predate a maintained index. See the `docs/decisions/` directory listing for the full set.

## Spec Coverage

| Spec | Topic | ADRs | Status |
|---|---|---|---|
| 001 | Authentication & Sessions | — | Not yet addressed |
| 002 | File & Folder Management | — | Not yet addressed |
| 003 | Upload & Download | — | Not yet addressed |
| 004 | File Preview | — | Not yet addressed |
| 005 | File Versioning | — | Not yet addressed |
| 006 | Multi-Device Sync | 016 | Upload aggregators; in-flight progress local-only |
| 007 | Conflict Resolution | — | Not yet addressed |
| 008 | Offline Access | — | Not yet addressed |
| 009 | Storage Management | — | Not yet addressed |
| 010 | Camera Access | — | Not yet addressed |
| 011 | User Settings | — | Not yet addressed |
| 012 | Device Compatibility | — | Not yet addressed |
| 013 | Performance | — | Not yet addressed |
| 014 | Reliability | — | Not yet addressed |
| 015 | Security | — | Not yet addressed |
| 016 | Data Durability | — | Not yet addressed |

## ADR Template

Create `docs/decisions/NNN-short-name.md`:

```markdown
# ADR-NNN: Title

**Date:** YYYY-MM-DD
**Status:** Proposed | Accepted | Superseded by ADR-XXX
**Specs:** List of spec numbers this relates to (e.g., 003, 006, 014)

## Context
What prompted this decision? What problem are we solving?

## Decision
What did we decide and why?

## Alternatives Considered
What else was on the table? Why was it rejected?

## Consequences
What changes as a result? What trade-offs are we accepting?
```
