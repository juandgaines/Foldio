---
name: kmp-data-encryption
description: Encrypt data at rest in Room databases using TypeConverters, deterministic encryption, or SQLCipher. Use when encrypting database fields, protecting PII, or implementing data-at-rest encryption in Android or KMP.
---

# KMP Data Encryption

Protecting sensitive data at rest on the client device. Three strategies for encrypting data in Room databases.

## Quick Start

Load only the file relevant to your current task:

| Task | File |
|---|---|
| Choose an encryption strategy | `decision-guide.md` |
| Implement per-field TypeConverter encryption | `examples/typeconverter-encryption.md` |
| Implement deterministic encryption for lookups | `examples/deterministic-encryption.md` |
| Implement SQLCipher full-database encryption | `examples/sqlcipher-full-db.md` |

## Three Strategies

| Strategy | Queryable? | Sortable? | Use Case |
|---|---|---|---|
| **Per-field TypeConverter** | No | No | Secrets, tokens, PII (read/write only) |
| **Deterministic encryption** | Exact match | No | Email/username lookup (no partial match) |
| **SQLCipher full-database** | Yes (all SQL) | Yes | All data sensitive or compliance required |

## Decision Tree

- **Need to query/sort the encrypted field?** → SQLCipher (Strategy 3)
- **Need exact-match lookups only?** → Deterministic encryption (Strategy 2)
- **Field is read-only after encryption?** → Per-field TypeConverter (Strategy 1)

## Related Skills

- **kmp-encryption** — CryptoProvider for encrypt/decrypt operations, key derivation
- **kmp-room-database** — Entity, DAO, TypeConverter patterns, database migrations
- **kmp-dispatcher-provider** — Main-safety for crypto operations off the main thread
- **kmp-pagination** — Combine with Strategy 1 (plain fields for paging) or Strategy 3 (full encryption)
