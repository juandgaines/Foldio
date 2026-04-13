# Cross-Reference Audit Checklist

Run these checks systematically. Each section lists what to compare and what to look for.

---

## 1. Specs vs API Docs

**Files:** `docs/spec-sections/*.md` vs `docs/backend-api/*.md`

| Check | How |
|-------|-----|
| Endpoint paths match | Search spec for `/api/v1/` paths, verify each exists in API docs |
| Field names match | Compare spec payload examples vs API request/response schemas |
| Response shapes match | Paginated envelope vs plain array, nested vs flat |
| Error codes match | Compare spec error handling vs `09-errors.md` error catalogue |
| SSE event types match | Compare spec's event catalogue vs `05-sse-events.md` SyncEventType enum |
| SSE payload fields match | Compare spec's event payload descriptions vs API event DTOs |
| Pagination format match | Cursor-based vs offset, field names (nextCursor, hasMore) |
| Auth requirements match | Which endpoints need auth, token types, refresh behavior |
| Thresholds documented | Batch limits, TTLs, chunk sizes, retry counts from API reflected in spec |
| Required fields present | All required request fields mentioned in spec (e.g., currentPassword on PATCH /account) |
| Stale warnings | "Not implemented" notes for endpoints that now exist in API docs |

**Common traps found in prior audits:**
- Specs using `/items/` path for version endpoints that are actually under `/content-items/`
- Specs describing paginated envelope for endpoints that return plain arrays (e.g., recents)
- Specs missing SSE event types (SESSION_REVOKED was missing)
- Spec field names using camelCase variants that don't match API (processedCount vs processed)
- Specs not documenting required fields like currentPassword

---

## 2. Skills vs Project Standards

**Files:** `.claude/skills/*/SKILL.md` and `examples/*.md` vs project decisions

| Check | How |
|-------|-----|
| No deprecated APIs | Search for: EncryptedSharedPreferences, MasterKeys, MasterKey, EncryptedFile |
| Encryption algorithm | All references should say AES-256-CBC (project decision), not AES-256-GCM |
| Token encryption mandatory | kmp-token-management must say encryption is "Required", not "if needed" |
| Function naming consistent | safeDatabaseUpdate (not safeDatabaseCall) across all skills |
| EmptyResult typealias | kmp-error-handling must define `typealias EmptyResult<E> = Result<Unit, E>` |
| DataError.Connection exists | kmp-error-handling must include Connection enum (NOT_CONNECTED, MESSAGE_SEND_FAILED) |
| Text field pattern | Use value/onValueChange for v1 (note in kmp-design-system if TextFieldState is mentioned) |
| DataStore for storage | Never SharedPreferences for new code; always DataStore Preferences |

**How to search for deprecated APIs:**
```
grep -r "EncryptedSharedPref\|MasterKeys\|MasterKey\b" .claude/skills/
grep -r "SharedPreferences" .claude/skills/ --include="*.md"
```

---

## 3. Plan vs Skills

**Files:** `docs/implementation-plan/wave-*.md` vs `.claude/skills/*/SKILL.md`

| Check | How |
|-------|-----|
| Skill refs in steps | Each step's "Skill refs:" line lists skills that exist in .claude/skills/ |
| Code signatures match | Plan's code snippets (Result, DataError, etc.) match skill definitions |
| Dependency ordering valid | Step N's deliverables don't reference types from step N+1 |
| All deliverables have skill coverage | Every plan deliverable maps to at least one skill pattern |
| No orphaned skills | Every skill in .claude/skills/ is referenced by at least one plan step |
| Review checklists reference skills | Wave review steps (0.R, 1.R, etc.) have skill refs for reviewers |

**Common traps found in prior audits:**
- Plan step 0.7 (design system) referenced UiText before it was defined in step 0.8
- Three skills were orphaned (kmp-file-sync, kmp-architecture, kmp-feature-module)
- safeDatabaseUpdate had a dispatcher param in the plan but not in the skill

---

## 4. Agent Config vs Skills & Plan

**Files:** `.claude/agents/*.md` vs `.claude/skills/` directory vs `docs/implementation-plan/README.md`

| Check | How |
|-------|-----|
| Agent skills exist | Every skill in an agent's `skills:` list has a directory in .claude/skills/ |
| Needed skills present | Agents assigned to a plan step have the skills referenced in that step |
| No orphaned skills in agents | Skills listed in agent defs are actually useful for the agent's role |
| Source set constraints | shared-dev never assigned androidMain/iosMain work in plan |
| Tools match role | Read-only agents (reviewer, verifier) have no Write/Edit tools |
| Model matches CLAUDE.md | Agent model field matches CLAUDE.md agent table |
| Memory consistent | All agents use `memory: project` |

**Common traps found in prior audits:**
- shared-dev was missing kmp-data-encryption (needed for step 0.3)
- code-reviewer had no skills listed (needed kmp-architecture for review rules)

---

## 5. Encryption Consistency

**Files:** All encryption-related content across the project

| Check | How |
|-------|-----|
| Algorithm: AES-256-CBC everywhere | Grep for "GCM" across plan, skills, agents -- should be zero hits (except Keystore internal use) |
| Key storage: Keystore (Android), Keychain (iOS) | Verify no EncryptedSharedPreferences references |
| Token encryption mandatory | kmp-token-management says "Required", plan says encrypted storage |
| IV management: 16-byte prepend | All skills agree on IV handling for CBC mode |
| Backup exclusion | allowBackup=false (Android), NSURLIsExcludedFromBackupKey (iOS) in plan + skill |
| No deprecated APIs | Zero occurrences of EncryptedSharedPreferences, MasterKeys across all files |
| Worktree copies clean | .claude/worktrees/ copies (if any) don't contain stale deprecated patterns |

**Quick verification commands:**
```
grep -r "EncryptedSharedPref\|MasterKeys" .claude/ docs/ --include="*.md"
grep -r "AES.*GCM" docs/implementation-plan/ .claude/skills/kmp-encryption/ --include="*.md"
```

---

---

## 6. Context Hygiene

Run at **session end** and **before each new wave**. Goal: keep auto-memory and docs focused so context tokens aren't wasted on stale or duplicated content.

### Auto-memory (`/memory/`)

| Check | How |
|-------|-----|
| Session files older than 2 waves | List session_*.md files; delete any more than 2 waves behind current — actionable outcomes are already in docs |
| Broken MEMORY.md links | For every `[Title](file.md)` entry, confirm the file exists |
| Duplicate topics | Scan for memory files whose descriptions cover the same subject; merge or remove the older one |
| Stale project task files | `project_designer_task_*.md` or similar tracking files for completed/unblocked work — archive or delete |

**Session retention policy:** Keep the two most recent session files (current + prior sprint). Delete older ones; their outcomes live in docs, skills, and ADRs.

**How to delete safely:**
1. Remove the line from `MEMORY.md`
2. Delete the file
3. Fix any references in agent-memory files that point to the deleted path

### Agent memory (`.claude/agent-memory/*/`)

| Check | How |
|-------|-----|
| Completed-wave snapshots | `project_*.md` files describing Wave N work when Wave N is merged — archive to `agent-memory/archived/` |
| Stale deviation/audit files | Files marked "initial-audit" or "deviations-found" that predate the most recent fix cycle |
| MEMORY.md index accurate | Each agent's `MEMORY.md` lists only files that still exist in that agent's memory dir |

### Docs (`docs/`)

| Check | How |
|-------|-----|
| Duplicate acceptance dirs | Verify only `docs/acceptance-criteria/` exists — no `docs/acceptance/` shadow |
| Review iteration files | Keep only the `-final.md` version in `docs/reviews/`; move earlier iterations to `docs/archived-reviews/` |
| Design-cache for completed waves | After a wave merges, move wave-specific design-cache files to `docs/design-cache/archived/wave-N/` |
| Blocked task files | `docs/design-cache/*-pending-tasks.md` with status BLOCKED — move to `docs/blocked-tasks/` so they don't pollute the active cache |
| Orphaned screenshots | `.b64` files in `docs/design-cache/screenshots/` for features already shipped — move to wave subdirectory |
| `docs/inconsistency-report.md` | Append new audit results (never overwrite); mark resolved issues with ✓ |

### Cross-location reference integrity

| Check | How |
|-------|-----|
| Agent memory paths match actual files | Grep agent-memory `*.md` for `docs/` paths; verify each path exists |
| CLAUDE.md skill table up to date | Every skill in `.claude/skills/` should appear in the CLAUDE.md skill routing table |
| Spec-vs-Figma gap report committed | `docs/design-cache/spec-vs-figma-gap-report.md` (if present) should be committed, not left untracked |

---

## Running the Audit

### Full audit (before a new wave):

Deploy 6 parallel agents, one per audit type. Each agent reads the relevant files and reports mismatches using the INC-XX format.

### Quick audit (after a single doc change):

Run only the relevant audit type. For example, after editing spec 006, run only "Specs vs API Docs" for that spec.

### Session-end hygiene (after completing any wave or improvement):

Run only **Audit 6 — Context Hygiene**. Takes under 5 minutes and keeps memory lean for the next session.

### Post-audit:

1. Write findings to `docs/inconsistency-report.md` (append or replace)
2. Fix all Critical and High issues before proceeding
3. Update memory with audit results
