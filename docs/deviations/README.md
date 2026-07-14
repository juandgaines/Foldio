# Spec Deviations

When implementation intentionally differs from spec documents, track it here.

## Active Deviations

| # | Spec | Deviation | Severity |
|---|---|---|---|
| DEV-security-001 | 015-security §15.2/§15.3 | API key stored in client binary and sent on every request | Major |
| DEV-ios-transfer-001 | 014-reliability "survive app kill and device restart" | iOS background transfers do not survive user force-quit or device reboot (ADR-035); Android unaffected | Moderate |

## Deviation Template

Create `docs/deviations/NNN-short-name.md`:

```markdown
# DEV-NNN: Title

**Date:** YYYY-MM-DD
**Spec:** NNN-spec-name (section reference)
**Severity:** Minor | Moderate | Major
**Timeline:** Blocker | Tech Debt (1-2 weeks) | Future Consideration

## Spec Says
Quote or summarize what the spec requires.

## Implementation Does
What we actually built and how it differs.

## Reason
Why we deviated — technical constraint, scope decision, or intentional improvement.

## Resolution Plan
Will this be reconciled later, or is the deviation permanent?
```
