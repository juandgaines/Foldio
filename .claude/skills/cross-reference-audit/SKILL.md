---
name: cross-reference-audit
description: Cross-reference specs, API docs, skills, plan, and agent configs to find inconsistencies. Use when adding new specs, updating API docs, modifying skills, or before starting a new wave to verify alignment.
---

# Cross-Reference Audit

Systematic process to find inconsistencies across project documents. Run before each wave or after significant doc changes.

## Quick Start

| What to audit | File |
|---|---|
| Full audit checklist (all 5 audit types) | `examples/audit-checklist.md` |
| Previous audit results (30 resolved issues) | `docs/inconsistency-report.md` |

## When to Run

- Before starting a new wave (verify wave prerequisites are consistent)
- After modifying a spec document
- After updating API docs
- After adding or modifying a skill
- After changing agent definitions

## Audit Types

### 1. Specs vs API Docs
Cross-reference `docs/spec-sections/*.md` against `docs/backend-api/*.md`.

**Check:** endpoint paths, field names, response shapes, error codes, pagination format, TTLs, thresholds.

### 2. Skills vs Project Standards
Cross-reference `.claude/skills/*/` against current project decisions.

**Check:** deprecated APIs, algorithm choices (AES-256-CBC), naming conventions (safeDatabaseUpdate not safeDatabaseCall), mandatory patterns (encrypted token storage).

### 3. Plan vs Skills
Cross-reference `docs/implementation-plan/wave-*.md` against `.claude/skills/*/SKILL.md`.

**Check:** code signatures match, dependency ordering valid, all deliverables have skill coverage, no orphaned skills.

### 4. Agent Config vs Skills & Plan
Cross-reference `.claude/agents/*.md` against plan assignments and skill availability.

**Check:** agents have skills they need, source set constraints respected, tools match responsibilities.

### 5. Encryption Consistency
Cross-reference all encryption-related content across skills, specs, plan, and agents.

**Check:** algorithm consistency, key storage, no deprecated APIs (EncryptedSharedPreferences, MasterKeys), token encryption mandatory.

## Severity Classification

- **Critical** -- Will cause runtime failure (wrong endpoint, wrong field name, missing required field)
- **High** -- Will cause incorrect behavior (wrong response shape, missing error handling)
- **Medium** -- Documentation gap that could mislead (orphaned skill, ambiguous language)
- **Low** -- Minor inconsistency with no runtime impact

## Output Format

Each inconsistency gets:
```
INC-XX | SEVERITY | One-line title
Source A: [file:line] says X
Source B: [file:line] says Y
Impact: Why this matters
Resolution: What to change
```
