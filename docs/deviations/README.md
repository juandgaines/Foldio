# Spec Deviations

When implementation intentionally differs from spec documents, track it here.

## Active Deviations

| # | Spec | Deviation | Severity |
|---|---|---|---|
| DEV-security-001 | 015-security §15.2/§15.3 | API key stored in client binary and sent on every request | Major |
| DEV-ios-transfer-001 | 014-reliability "survive app kill and device restart" | iOS background transfers do not survive user force-quit or device reboot (ADR-035); Android unaffected | Moderate |
| DEV-storage-001 | 008-offline-access "previously downloaded files remain fully accessible while offline" | iOS storage relocation ships with no migration (ADR-036) — an upgrader who doesn't delete the app is logged out and loses offline pins until re-download; bites only if they upgrade *while offline*, since login needs network. One-time, upgrade-only, pre-GA. Caused by the path move, not the legacy sweeper | Minor |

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
